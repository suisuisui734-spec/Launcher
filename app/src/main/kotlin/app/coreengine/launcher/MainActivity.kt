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
import build.amphora.sdk.library.Game
import build.amphora.sdk.session.LaunchPresentation
import build.amphora.sdk.session.LaunchResult
import build.amphora.sdk.session.LaunchTarget
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val sdk by lazy { AmphoraSdk.get(applicationContext) }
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
            text = "COREENGINE"
            textSize = 25f
        })
        content.addView(TextView(this).apply {
            text = "Windows game runtime for Android ARM64"
            textSize = 14f
        })

        status = TextView(this).apply {
            text = "Memeriksa runtime…"
            textSize = 14f
            setPadding(0, 24, 0, 16)
        }
        content.addView(status)

        filesButton = button("Izinkan akses folder game") {
            val uri = Uri.fromParts("package", packageName, null)
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, uri))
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
            val exe = File(path.text.toString().trim())
            lifecycleScope.launch {
                status.text = when (val result = sdk.library.add(exe)) {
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
                launchButton.isEnabled = selectedGame != null
            }
        }

        launchButton = button("Jalankan game") {
            val game = selectedGame ?: return@button
            lifecycleScope.launch {
                status.text = when (
                    val result = sdk.sessions.launch(
                        LaunchTarget.Play(game),
                        LaunchPresentation(hostActivity = this@MainActivity),
                    )
                ) {
                    is LaunchResult.Started -> "Sesi dimulai: ${result.sessionId}"
                    is LaunchResult.Busy -> "Sesi lain sedang berjalan: ${result.session.title}"
                    LaunchResult.RuntimeNotReady -> "Runtime belum siap. Pasang runtime terlebih dahulu."
                    is LaunchResult.Failed -> "Gagal menjalankan game: ${result.message}"
                }
            }
        }
        launchButton.isEnabled = false

        endButton = button("Akhiri sesi") {
            lifecycleScope.launch {
                sdk.sessions.end()
                status.text = "Permintaan mengakhiri sesi dikirim."
            }
        }

        setContentView(ScrollView(this).apply { addView(content) })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(sdk.runtime.state, sdk.sessions.state, ::Pair).collect { (runtime, session) ->
                    status.text = "Runtime: $runtime\nSesi: $session"
                    installButton.isEnabled = runtime !is build.amphora.sdk.engine.RuntimeState.Ready
                    launchButton.isEnabled =
                        runtime is build.amphora.sdk.engine.RuntimeState.Ready && selectedGame != null
                    endButton.isEnabled = session is build.amphora.sdk.session.SessionState.Live
                }
            }
        }
    }

    private fun installBundledRuntime() {
        lifecycleScope.launch {
            try {
                val archiveName = sdk.recipe.runtime.archiveName
                val directory = requireNotNull(getExternalFilesDir(null))
                val target = File(directory, archiveName)
                if (!target.isFile || target.length() != sdk.recipe.runtime.size) {
                    status.text = "Menyalin runtime bawaan APK…"
                    withContext(Dispatchers.IO) {
                        val temporary = File(directory, "$archiveName.part")
                        assets.open(archiveName).use { input ->
                            temporary.outputStream().buffered().use { output -> input.copyTo(output) }
                        }
                        check(temporary.length() == sdk.recipe.runtime.size) {
                            "Ukuran runtime hasil salin tidak cocok"
                        }
                        if (target.exists()) check(target.delete()) { "Tidak dapat mengganti arsip runtime lama" }
                        check(temporary.renameTo(target)) { "Tidak dapat menyiapkan arsip runtime" }
                    }
                }
                // RuntimeManager detects this exact archive name in getExternalFilesDir(null)
                // and performs its normal SHA-256, manifest, and extraction checks offline.
                sdk.runtime.install()
            } catch (error: Exception) {
                status.text = "Gagal menyiapkan runtime: ${error.message ?: error.javaClass.simpleName}"
            }
        }
    }

    override fun onResume() {
        super.onResume()
        filesButton.isEnabled = !Environment.isExternalStorageManager()
    }
}
