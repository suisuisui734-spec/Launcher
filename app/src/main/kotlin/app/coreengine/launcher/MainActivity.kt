package app.coreengine.launcher

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import build.amphora.sdk.AmphoraSdk
import build.amphora.sdk.library.AddResult
import build.amphora.sdk.engine.RuntimeState
import build.amphora.sdk.library.Game
import build.amphora.sdk.session.LaunchPresentation
import build.amphora.sdk.session.LaunchResult
import build.amphora.sdk.session.LaunchTarget
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    // Do not construct the native SDK during Activity startup. A host app must
    // be able to open and show diagnostics even if device probing fails.
    private var sdkInstance: AmphoraSdk? = null
    private var monitoringStarted = false
    private var selectedGame: Game? = null

    private lateinit var status: TextView
    private lateinit var path: EditText
    private lateinit var installButton: Button
    private lateinit var addButton: Button
    private lateinit var launchButton: Button
    private lateinit var filesButton: Button
    private lateinit var endButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (20 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
            gravity = Gravity.TOP
        }

        fun button(label: String, action: () -> Unit): Button =
            Button(this).apply {
                text = label
                setOnClickListener { action() }
            }.also(content::addView)

        content.addView(TextView(this).apply {
            text = "LAUNCHER"
            textSize = 25f
        })
        content.addView(TextView(this).apply {
            text = "Amphora SDK host • CoreEngine runtime"
            textSize = 14f
        })

        status = TextView(this).apply {
            text = "Aplikasi siap. Runtime akan diperiksa saat kamu memilih Pasang runtime."
            textSize = 14f
            setPadding(0, 24, 0, 16)
        }
        content.addView(status)

        filesButton = button("Izinkan akses folder game") {
            try {
                val uri = Uri.fromParts("package", packageName, null)
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, uri))
            } catch (error: Exception) {
                status.text = "Tidak dapat membuka izin folder: ${error.message ?: error.javaClass.simpleName}"
            }
        }
        installButton = button("Pasang runtime CoreEngine") {
            installBundledRuntime()
        }

        path = EditText(this).apply {
            hint = "Path lengkap ke file .exe"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        content.addView(path)

        addButton = button("Tambahkan game") {
            val engine = obtainSdk() ?: return@button
            val exe = File(path.text.toString().trim())
            lifecycleScope.launch {
                try {
                    status.text = when (val result = engine.library.add(exe)) {
                        is AddResult.Added -> {
                            selectedGame = result.game
                            "Game dipilih: ${result.game.title}"
                        }
                        is AddResult.AlreadyAdded -> {
                            selectedGame = result.game
                            "Game sudah ada: ${result.game.title}"
                        }
                        is AddResult.Rejected -> "Tidak dapat menambahkan game: ${result.reason}"
                    }
                    refreshButtonStates(engine)
                } catch (error: Throwable) {
                    showSdkError("Gagal menambahkan game", error)
                }
            }
        }

        launchButton = button("Jalankan game") {
            val engine = obtainSdk() ?: return@button
            val game = selectedGame ?: return@button
            lifecycleScope.launch {
                try {
                    status.text = when (
                        val result = engine.sessions.launch(
                            LaunchTarget.Play(game),
                            LaunchPresentation(hostActivity = this@MainActivity),
                        )
                    ) {
                        is LaunchResult.Started -> "Sesi dimulai: ${result.sessionId}"
                        is LaunchResult.Busy -> "Sesi lain sedang berjalan: ${result.session.title}"
                        LaunchResult.RuntimeNotReady -> "Runtime belum siap. Pasang runtime terlebih dahulu."
                        is LaunchResult.Failed -> "Gagal menjalankan game: ${result.message}"
                    }
                } catch (error: Throwable) {
                    showSdkError("Gagal menjalankan game", error)
                }
            }
        }
        launchButton.isEnabled = false

        endButton = button("Akhiri sesi") {
            val engine = obtainSdk() ?: return@button
            lifecycleScope.launch {
                try {
                    engine.sessions.end()
                    status.text = "Permintaan mengakhiri sesi dikirim."
                } catch (error: Throwable) {
                    showSdkError("Gagal mengakhiri sesi", error)
                }
            }
        }
        endButton.isEnabled = false

        setContentView(ScrollView(this).apply { addView(content) })
        filesButton.isEnabled = !Environment.isExternalStorageManager()
    }

    private fun obtainSdk(): AmphoraSdk? {
        return try {
            val engine = sdkInstance ?: AmphoraSdk.get(applicationContext).also { sdkInstance = it }
            startSdkMonitoring(engine)
            engine
        } catch (error: Throwable) {
            showSdkError("SDK CoreEngine gagal diinisialisasi", error)
            null
        }
    }

    private fun startSdkMonitoring(engine: AmphoraSdk) {
        if (monitoringStarted) return
        monitoringStarted = true
        lifecycleScope.launch {
            try {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    combine(engine.runtime.state, engine.sessions.state, ::Pair).collect { (runtime, session) ->
                        status.text = "CoreEngine Runtime\n${describeRuntimeState(runtime)}\nSesi: $session"
                        refreshButtonStates(engine)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                monitoringStarted = false
                showSdkError("Pemantauan runtime gagal", error)
            }
        }
    }

    private fun describeRuntimeState(state: RuntimeState): String = when (state) {
        RuntimeState.Checking -> "Memeriksa instalasi…"
        is RuntimeState.Missing ->
            "Belum terpasang\nArsip: ${state.artifact.archiveName}\nArsip lokal cocok: ${state.sideloaded}"
        is RuntimeState.Working ->
            "Memasang: ${state.phase.label} (${state.done}/${state.total})"
        is RuntimeState.Ready -> "SIAP: ${state.runtime.manifest.name}"
        is RuntimeState.Failed ->
            "GAGAL: ${state.error.message}\nArsip: ${state.artifact.archiveName}"
    }

    private fun refreshButtonStates(engine: AmphoraSdk) {
        val runtime = engine.runtime.state.value
        val session = engine.sessions.state.value
        installButton.isEnabled = runtime !is RuntimeState.Ready && runtime !is RuntimeState.Working
        launchButton.isEnabled = runtime is RuntimeState.Ready && selectedGame != null
        endButton.isEnabled = session is build.amphora.sdk.session.SessionState.Live
    }

    private fun showSdkError(prefix: String, error: Throwable) {
        val detail = error.message ?: error.javaClass.name
        status.text = "$prefix: $detail"
    }

    private fun installBundledRuntime() {
        val engine = obtainSdk() ?: return
        lifecycleScope.launch {
            try {
                val archiveName = engine.recipe.runtime.archiveName
                val directory = requireNotNull(getExternalFilesDir(null))
                val target = File(directory, archiveName)
                if (!target.isFile || target.length() != engine.recipe.runtime.size) {
                    status.text = "Menyalin runtime bawaan APK…"
                    withContext(Dispatchers.IO) {
                        val temporary = File(directory, "$archiveName.part")
                        assets.open(archiveName).use { input ->
                            temporary.outputStream().buffered().use { output -> input.copyTo(output) }
                        }
                        check(temporary.length() == engine.recipe.runtime.size) {
                            "Ukuran runtime hasil salin tidak cocok"
                        }
                        if (target.exists()) check(target.delete()) { "Tidak dapat mengganti arsip runtime lama" }
                        check(temporary.renameTo(target)) { "Tidak dapat menyiapkan arsip runtime" }
                    }
                }
                check(target.isFile && target.length() == engine.recipe.runtime.size) {
                    "Arsip lokal tidak cocok: ditemukan ${target.length()} byte, recipe meminta ${engine.recipe.runtime.size} byte"
                }
                status.text = "Arsip CoreEngine cocok. SDK sedang memverifikasi dan memasang runtime…"
                engine.runtime.install()
            } catch (error: Throwable) {
                showSdkError("Gagal menyiapkan/memasang runtime", error)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::filesButton.isInitialized) {
            filesButton.isEnabled = !Environment.isExternalStorageManager()
        }
    }
}
