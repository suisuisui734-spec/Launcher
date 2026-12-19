#!/usr/bin/env python3
"""Validate a CoreEngine runtime release and inject its recipe into the pinned Amphora SDK."""
from __future__ import annotations

import argparse
import hashlib
import json
import shutil
import tarfile
from pathlib import Path


def read_env(path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip()
    return values


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--recipe", required=True, type=Path)
    parser.add_argument("--runtime-env", required=True, type=Path)
    parser.add_argument("--archive", required=True, type=Path)
    parser.add_argument("--assets-dir", required=True, type=Path)
    args = parser.parse_args()

    env = read_env(args.runtime_env)
    required = (
        "RUNTIME_TARGET", "RUNTIME_NAME", "RUNTIME_SHA256",
        "RUNTIME_SIZE", "RUNTIME_FILES", "RUNTIME_BYTES",
    )
    missing = [key for key in required if not env.get(key)]
    if missing:
        raise SystemExit(f"runtime.env missing required keys: {', '.join(missing)}")

    actual_hash = sha256(args.archive)
    if actual_hash.lower() != env["RUNTIME_SHA256"].lower():
        raise SystemExit("CoreEngine runtime archive SHA-256 does not match runtime.env")
    if args.archive.stat().st_size != int(env["RUNTIME_SIZE"]):
        raise SystemExit("CoreEngine runtime archive size does not match runtime.env")
    if env["RUNTIME_TARGET"] != "android-arm64-bionic":
        raise SystemExit(f"Unsupported runtime target: {env['RUNTIME_TARGET']}")

    with tarfile.open(args.archive, mode="r:xz") as archive:
        manifest_member = next(
            (item for item in archive.getmembers()
             if item.name.lstrip("./") == "amphora-runtime.json" and item.isfile()),
            None,
        )
        if manifest_member is None:
            raise SystemExit("Runtime archive has no root amphora-runtime.json")
        manifest_stream = archive.extractfile(manifest_member)
        if manifest_stream is None:
            raise SystemExit("Could not read runtime manifest")
        manifest = json.load(manifest_stream)
        member_names = {item.name.lstrip("./") for item in archive.getmembers()}
        for required_path in (manifest.get("loader"), manifest.get("server"), manifest.get("mesa", {}).get("vulkanWrapper")):
            if required_path and required_path not in member_names:
                raise SystemExit(f"Runtime archive is missing required path: {required_path}")
        regular_files = [
            item for item in archive.getmembers()
            if item.isfile() and item.name.lstrip("./") != "amphora-runtime.json"
        ]
        file_count = len(regular_files)
        byte_count = sum(item.size for item in regular_files)

    if manifest.get("target") != "android-arm64-bionic":
        raise SystemExit("Runtime manifest target mismatch")
    if manifest.get("abi") != "arm64-v8a":
        raise SystemExit("Runtime manifest is not arm64-v8a")
    if manifest.get("name") != env["RUNTIME_NAME"]:
        raise SystemExit("Runtime name mismatch between runtime.env and manifest")
    if file_count != int(env["RUNTIME_FILES"]) or byte_count != int(env["RUNTIME_BYTES"]):
        raise SystemExit("Archive file/byte totals do not match runtime.env")
    if manifest.get("files") != file_count or manifest.get("bytes") != byte_count:
        raise SystemExit("Runtime manifest file/byte totals do not match archive")
    mesa = manifest.get("mesa") or {}
    wrapper = mesa.get("vulkanWrapper")
    if not wrapper:
        raise SystemExit(
            "Runtime has no non-Adreno Vulkan wrapper; refusing to package a Mali-targeted launcher"
        )

    recipe = json.loads(args.recipe.read_text(encoding="utf-8"))
    recipe["target"] = "android-arm64-bionic"
    recipe["id"] = f"coreengine-{env['RUNTIME_NAME']}"
    recipe["channelSeq"] = 1
    recipe["fixesSeq"] = 1
    recipe.pop("shaderCacheUrl", None)
    recipe["runtime"] = {
        "name": env["RUNTIME_NAME"],
        "url": (
            "https://github.com/suisuisui734-spec/CoreEngine/releases/download/"
            "runtime-latest/coreengine-runtime.tar.xz"
        ),
        "sha256": actual_hash,
        "size": args.archive.stat().st_size,
        "files": file_count,
        "bytes": byte_count,
    }

    components = ["wine"]
    if manifest.get("fex"):
        components.append("fex")
    if manifest.get("dxvk"):
        components.append("dxvk")
    if manifest.get("vkd3d"):
        components.append("vkd3d")
    if mesa:
        components.append("mesa")
        if mesa.get("wgl"):
            components.append("opengl")
    # CoreEngine packages Wine's Android audio backend.
    components.append("audio")
    if manifest.get("media"):
        components.append("media")
    recipe["components"] = components
    recipe["fixes"] = []

    args.recipe.write_text(json.dumps(recipe, indent=2) + "\n", encoding="utf-8")
    args.assets_dir.mkdir(parents=True, exist_ok=True)
    bundled_archive = args.assets_dir / f"{env['RUNTIME_NAME']}.tar.xz"
    shutil.copyfile(args.archive, bundled_archive)
    print(
        "COREENGINE_RECIPE_OK "
        f"name={env['RUNTIME_NAME']} sha256={actual_hash} "
        f"archive={args.archive.stat().st_size} files={file_count} bytes={byte_count} "
        f"vulkan_wrapper={wrapper} bundled_asset={bundled_archive.name}"
    )


if __name__ == "__main__":
    main()
