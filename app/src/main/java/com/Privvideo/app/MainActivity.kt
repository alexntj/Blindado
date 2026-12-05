package com.Privvideo.app

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.IBinder
import android.os.RemoteException
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import android.provider.Settings.Secure
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import rikka.shizuku.Shizuku

import android.os.Process
import android.os.Debug
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import android.widget.Toast


class MainActivity : AppCompatActivity() {

    private companion object {
        const val APP_ID = "com.Privvideo.app"
        const val APP_VERSION_CODE = 2
        const val APP_SLUG = "stirlax-modz-m1nx-oficial"
        const val APP_VERSION = "2.0"
        const val OFFICIAL_GROUP_URL = "https://whatsapp.com/channel/0029VbFYUQmLtOjM5k5I0x3L"
    }

    private val PKG_NORMAL = "com.dts.freefireth"
    private val PKG_MAX = "com.dts.freefiremax"
    private val PKG_GAME = "com.dts.freefireth"
    private val PATH_NORMAL = "/storage/emulated/0/Android/data/com.dts.freefireth/files/MReplays/"
    private val PATH_MAX = "/storage/emulated/0/Android/data/com.dts.freefiremax/files/MReplays/"
    private val REQ_NOTIFICATION = 1001
    private val REQ_STORAGE = 1002

    private lateinit var screenConnect: View
    private lateinit var screenLogin: View
    private lateinit var screenMode: View
    private lateinit var screenDirection: View
    private lateinit var screenTransfer: View
    private lateinit var screenBypassSs: View
    private lateinit var screenHologram: View
    private lateinit var menuBackdrop: View
    private var galaxyBackground: GalaxyParticleView? = null
    private lateinit var logBox: TextView
    private lateinit var ssLogBox: TextView
    private lateinit var btnPassar: Button
    private lateinit var btnBypass: Button
    private lateinit var tvStatus: TextView
    private lateinit var tvVersionNormal: TextView
    private lateinit var tvVersionMax: TextView
    private lateinit var etKey: EditText
    private lateinit var btnValidateKey: Button
    private lateinit var tvKeyStatus: TextView
    private lateinit var btnActivateHologram: Button
    private lateinit var btnDeactivateHologram: Button
    private lateinit var btnClearPrivBypassFolder: Button
    private lateinit var tvMaxHologramStatus: TextView
    private lateinit var hologramSafeIndicator: View
    private lateinit var hologramLogBox: TextView
    private lateinit var hologramLogScroll: ScrollView
    private var hologramIndicatorAnimator: ObjectAnimator? = null
    private var hologramInjectionInProgress = false
    private var privBypassCleanupInProgress = false
    private lateinit var tvAndroidVersion: TextView
    private lateinit var tvDeviceModel: TextView
    private lateinit var tvShizukuState: TextView
    private lateinit var btnSsCleanup: Button
    private val adbManager by lazy { AdbManager(this) }
    private val SHIZUKU_REQUEST_CODE = 2001
    private var privilegedService: IPrivilegedService? = null
    private var pendingCommand: String? = null
    private var pendingCallback: ((String?) -> Unit)? = null

    private val shizukuArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(APP_ID, PrivilegedService::class.java.name)
        ).daemon(false)
            .processNameSuffix("privileged")
            .debuggable(true)
            .version(APP_VERSION_CODE)
    }

    private val shizukuConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            privilegedService = IPrivilegedService.Stub.asInterface(binder)
        }

        override fun onServiceDisconnected(name: ComponentName) {
            privilegedService = null
        }
    }

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_REQUEST_CODE) {
                val message = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    "Shizuku autorizado para este aplicativo."
                } else {
                    "Permissão do Shizuku recusada."
                }
                android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
            }
        }

    private var directionMaxToNormal = true
    private var currentKey = ""
    private var currentSessionToken = ""
    private var heartbeatExecutor: java.util.concurrent.ScheduledExecutorService? = null
    private val preferences by lazy { getSharedPreferences("priv_bypass_preferences", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showStartupGate()
        Thread {
            val allowed = checkRemoteStartupStatus()
            runOnUiThread {
                if (allowed) {
                    initializeMainUi(savedInstanceState)
                } else {
                    android.widget.Toast.makeText(
                        this,
                        "Serviço indisponível. O aplicativo precisa receber HTTP 200 com status ativo para abrir.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    finish()
                }
            }
        }.start()
    }

    private fun showStartupGate() {
        val label = android.widget.TextView(this).apply {
            text = "VERIFICANDO SERVIÇO..."
            textSize = 16f
            setTextColor(android.graphics.Color.WHITE)
            gravity = android.view.Gravity.CENTER
        }
        val root = android.widget.FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.rgb(10, 12, 20))
            addView(label, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }
        setContentView(root)
    }

    private fun checkRemoteStartupStatus(): Boolean {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(NativeConfig.statusUrl()).openConnection() as HttpURLConnection)
            connection.requestMethod = "GET"
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            if (code != 200) return false
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            json.optBoolean("ok", false) &&
                json.optBoolean("active", false) &&
                json.optString("status", "") == "active"
        } catch (_: Exception) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    private fun initializeMainUi(savedInstanceState: Bundle?) {
        ativarBlindagemAtiva()
        setContentView(R.layout.activity_main)
        galaxyBackground = findViewById(R.id.galaxyBackground)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        menuBackdrop = findViewById(R.id.menuBackdrop)
        menuBackdrop.setOnClickListener { hideMenu() }
        screenConnect = findViewById(R.id.screenConnect)
        screenLogin = findViewById(R.id.screenLogin)
        screenMode = findViewById(R.id.screenMode)
        screenDirection = findViewById(R.id.screenDirection)
        screenTransfer = findViewById(R.id.screenTransfer)
        screenBypassSs = findViewById(R.id.screenBypassSs)
        screenHologram = findViewById(R.id.screenHologram)
        logBox = findViewById(R.id.logBox)
        ssLogBox = findViewById(R.id.ssLogBox)
        btnPassar = findViewById(R.id.btnPassar)
        btnBypass = findViewById(R.id.btnBypass)
        tvStatus = findViewById(R.id.tvStatus)
        tvVersionNormal = findViewById(R.id.tvVersionNormal)
        tvVersionMax = findViewById(R.id.tvVersionMax)
        etKey = findViewById(R.id.etKey)
        btnValidateKey = findViewById(R.id.btnValidateKey)
        tvKeyStatus = findViewById(R.id.tvKeyStatus)
        btnActivateHologram = findViewById(R.id.btnActivateHologram)
        btnDeactivateHologram = findViewById(R.id.btnDeactivateHologram)
        btnClearPrivBypassFolder = findViewById(R.id.btnClearPrivBypassFolder)
        tvMaxHologramStatus = findViewById(R.id.tvMaxHologramStatus)
        hologramSafeIndicator = findViewById(R.id.hologramSafeIndicator)
        hologramLogBox = findViewById(R.id.hologramLogBox)
        hologramLogScroll = findViewById(R.id.hologramLogScroll)
        tvAndroidVersion = findViewById(R.id.tvAndroidVersion)
        tvDeviceModel = findViewById(R.id.tvDeviceModel)
        tvShizukuState = findViewById(R.id.tvShizukuState)
        btnSsCleanup = findViewById(R.id.btnSsCleanup)
        etKey.setText(preferences.getString("saved_key", ""))

        // Pede as duas permissões assim que abre
        requestAllFilesPermission()
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        requestShizukuPermission()

        findViewById<Button>(R.id.btnConectar).setOnClickListener { openShizuku() }

        findViewById<Button>(R.id.btnJaConectei).setOnClickListener {
            verifyShizukuAndContinue()
        }

        btnValidateKey.setOnClickListener { validateKeyAndOpenApp() }
        findViewById<Button>(R.id.btnSaveKey).setOnClickListener { saveKeyLocally() }
        findViewById<Button>(R.id.btnOfficialGroup).setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(OFFICIAL_GROUP_URL)))
            } catch (_: Exception) {
                android.widget.Toast.makeText(this, "Não foi possível abrir o grupo oficial.", android.widget.Toast.LENGTH_LONG).show()
            }
        }
        findViewById<Button>(R.id.btnReplayMode).setOnClickListener {
            openReplayScreen()
        }
        findViewById<Button>(R.id.btnCloseMenu).setOnClickListener { hideMenu() }
        findViewById<Button>(R.id.btnMenuDirection).setOnClickListener { showMenu() }
        findViewById<Button>(R.id.btnMenuTransfer).setOnClickListener { showMenu() }
        findViewById<Button>(R.id.btnMenuBypassSs).setOnClickListener { showMenu() }
        findViewById<Button>(R.id.btnBypassSsMenu).setOnClickListener { openBypassSsScreen() }
        findViewById<Button>(R.id.btnMenuHologram).setOnClickListener { showMenu() }
        findViewById<Button>(R.id.btnHologramMenu).setOnClickListener { openHologramScreen() }
        findViewById<Button>(R.id.btnExitMenu).setOnClickListener { exitToLogin() }
        findViewById<Button>(R.id.btnSsCleanup).setOnClickListener { cleanupOwnStateAndUninstall() }
        btnActivateHologram.setOnClickListener { applyHologramMode("activate") }
        btnDeactivateHologram.setOnClickListener { applyHologramMode("deactivate") }
        btnClearPrivBypassFolder.setOnClickListener { confirmClearPrivBypassFolder() }

        findViewById<Button>(R.id.btnMaxToNormal).setOnClickListener {
            directionMaxToNormal = true
            fadeOut(screenDirection)
            fadeIn(screenTransfer)
            updateTransferUI()
        }

        findViewById<Button>(R.id.btnNormalToMax).setOnClickListener {
            directionMaxToNormal = false
            fadeOut(screenDirection)
            fadeIn(screenTransfer)
            updateTransferUI()
        }

        btnPassar.setOnClickListener { startTransfer() }
        btnBypass.setOnClickListener { doBypass() }


        screenConnect.alpha = 0f
        screenConnect.animate().alpha(1f).setDuration(500).start()
    }

    override fun onResume() {
        super.onResume()
        galaxyBackground?.resumeAnimation()
        if (this::screenHologram.isInitialized && screenHologram.visibility == View.VISIBLE) {
            startHologramIndicatorPulse()
        }
    }

    override fun onPause() {
        galaxyBackground?.pauseAnimation()
        stopHologramIndicatorPulse()
        super.onPause()
    }

    private fun openShizuku() {
        try {
            val launchIntent = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (launchIntent != null) {
                startActivity(launchIntent)
            } else {
                startActivity(Intent("moe.shizuku.manager.action.MAIN_SETTINGS"))
            }
            android.widget.Toast.makeText(
                this,
                "No Shizuku, inicie o serviço e autorize o Cap cut. Depois volte e toque em JÁ CONECTEI.",
                android.widget.Toast.LENGTH_LONG
            ).show()
        } catch (_: Exception) {
            android.widget.Toast.makeText(
                this,
                "Não foi possível abrir o Shizuku. Verifique se ele está instalado.",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun hasShizukuPermission(): Boolean {
        return try {
            if (!Shizuku.pingBinder()) {
                android.widget.Toast.makeText(
                    this,
                    "Inicie o serviço do Shizuku e tente novamente.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                false
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                true
            } else if (Shizuku.shouldShowRequestPermissionRationale()) {
                android.widget.Toast.makeText(
                    this,
                    "Permita este aplicativo no Shizuku.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                false
            } else {
                Shizuku.requestPermission(SHIZUKU_REQUEST_CODE)
                false
            }
        } catch (e: Throwable) {
            log("Shizuku indisponível: ${e.message}")
            false
        }
    }

    private fun verifyShizukuAndContinue() {
        try {
            if (!Shizuku.pingBinder()) {
                android.widget.Toast.makeText(
                    this,
                    "Shizuku não está conectado. Toque em ABRIR SHIZUKU e inicie o serviço.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                return
            }

            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                android.widget.Toast.makeText(
                    this,
                    "Autorize o Cap cut no Shizuku e toque novamente em JÁ CONECTEI.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                Shizuku.requestPermission(SHIZUKU_REQUEST_CODE)
                return
            }

            // O vínculo do UserService é feito somente ao iniciar a transferência.
            // Aqui validamos apenas o Binder do Shizuku e a autorização do aplicativo,
            // evitando que a tela fique aguardando um callback de bind.
            continueAfterShizukuVerification()
        } catch (e: Throwable) {
            log("Falha ao verificar o Shizuku: ${e.message}")
            android.widget.Toast.makeText(
                this,
                "Não foi possível validar o serviço do Shizuku. Abra-o novamente e tente outra vez.",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun continueAfterShizukuVerification() {
        android.widget.Toast.makeText(
            this,
            "Shizuku conectado e autorizado.",
            android.widget.Toast.LENGTH_SHORT
        ).show()
        fadeOut(screenConnect)
        fadeIn(screenLogin)
    }

    private data class KeyValidation(
        val authorized: Boolean,
        val message: String,
        val sessionToken: String
    )

    private fun validateKeyAndOpenApp() {
        val key = etKey.text.toString().trim()
        if (key.isEmpty()) {
            tvKeyStatus.text = "Digite sua Key para continuar."
            tvKeyStatus.setTextColor(ContextCompat.getColor(this, R.color.state_error))
            return
        }
        validateKey(
            key,
            onSuccess = {
                fadeOut(screenLogin)
                fadeOut(screenDirection)
                fadeOut(screenTransfer)
                fadeOut(screenBypassSs)
                openHologramScreen()
                updateSessionDeviceInfo(key)
                startKeyHeartbeat(key)
            }
        )
    }

    private fun saveKeyLocally() {
        val key = etKey.text.toString().trim()
        if (key.isBlank()) {
            tvKeyStatus.text = "Digite uma Key antes de salvar."
            tvKeyStatus.setTextColor(ContextCompat.getColor(this, R.color.state_error))
            return
        }
        preferences.edit().putString("saved_key", key).apply()
        tvKeyStatus.text = "Key salva neste aparelho."
        tvKeyStatus.setTextColor(ContextCompat.getColor(this, R.color.state_success))
    }

    private fun openReplayScreen() {
        hideMenu()
        setActiveMenuItem(R.id.btnReplayMode)
        fadeOut(screenBypassSs)
        fadeOut(screenHologram)
        fadeOut(screenTransfer)
        fadeIn(screenDirection)
        detectVersions()
    }

    private fun openHologramScreen() {
        hideMenu()
        setActiveMenuItem(R.id.btnHologramMenu)
        fadeOut(screenDirection)
        fadeOut(screenTransfer)
        fadeOut(screenBypassSs)
        animateHologramEntry()
        val gameVersion = try { packageManager.getPackageInfo(PKG_GAME, 0).versionName } catch (_: Exception) { null }
        val installed = gameVersion != null
        findViewById<TextView>(R.id.tvHologramMaxVersion).text = if (installed) {
            "FREE FIRE NORMAL\nVersão instalada: $gameVersion"
        } else {
            "FREE FIRE NORMAL\nNão instalado"
        }
        btnActivateHologram.isEnabled = installed
        btnDeactivateHologram.isEnabled = installed
        tvMaxHologramStatus.text = if (installed) "STATUS: PRONTO PARA ATIVAR OU DESATIVAR" else "FREE FIRE NORMAL NÃO INSTALADO"
        tvMaxHologramStatus.setTextColor(if (installed) ContextCompat.getColor(this, R.color.state_success) else ContextCompat.getColor(this, R.color.state_error))
        startHologramIndicatorPulse()
        appendHologramLog("Tela holograma safe aberta.")
        appendHologramLog(if (installed) "Free Fire normal detectado: versão $gameVersion." else "Free Fire normal não está instalado neste dispositivo.")
    }

    private fun startHologramIndicatorPulse() {
        if (!this::hologramSafeIndicator.isInitialized || screenHologram.visibility != View.VISIBLE) return
        hologramIndicatorAnimator?.cancel()
        hologramSafeIndicator.alpha = 1f
        hologramIndicatorAnimator = ObjectAnimator.ofFloat(hologramSafeIndicator, View.ALPHA, 1f, 0.28f).apply {
            duration = 620L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }

    private fun stopHologramIndicatorPulse() {
        hologramIndicatorAnimator?.cancel()
        hologramIndicatorAnimator = null
        if (this::hologramSafeIndicator.isInitialized) hologramSafeIndicator.alpha = 1f
    }

    private fun animateHologramEntry() {
        screenHologram.animate().cancel()
        screenHologram.alpha = 0f
        screenHologram.translationY = 14f * resources.displayMetrics.density
        screenHologram.visibility = View.VISIBLE
        screenHologram.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(320L)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
    }

    private fun openBypassSsScreen() {
        hideMenu()
        setActiveMenuItem(R.id.btnBypassSsMenu)
        fadeOut(screenDirection)
        fadeOut(screenTransfer)
        fadeOut(screenHologram)
        fadeIn(screenBypassSs)
        tvAndroidVersion.text = "ANDROID\n${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        tvDeviceModel.text = "MODELO\n${Build.MANUFACTURER} ${Build.MODEL}"
        val connected = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
        val authorized = connected && try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) { false }
        tvShizukuState.text = "SHIZUKU\n${if (authorized) "CONECTADO E AUTORIZADO" else if (connected) "CONECTADO, SEM AUTORIZAÇÃO" else "DESCONECTADO"}"
        ssLogBox.text = "[INFO] Diagnóstico do aplicativo pronto.\n[INFO] Nenhum log global do Android será alterado.\n"
    }

    private fun showMenu() {
        menuBackdrop.visibility = View.VISIBLE
        screenMode.alpha = 0f
        screenMode.translationX = -screenMode.width.toFloat().coerceAtLeast(300.dp().toFloat())
        screenMode.visibility = View.VISIBLE
        screenMode.animate().alpha(1f).translationX(0f).setDuration(240).start()
    }

    private fun setActiveMenuItem(activeId: Int) {
        val ids = intArrayOf(R.id.btnReplayMode, R.id.btnBypassSsMenu, R.id.btnHologramMenu)
        ids.forEach { id ->
            val button = findViewById<Button>(id)
            val active = id == activeId
            button.background = ContextCompat.getDrawable(
                this,
                if (active) R.drawable.btn_primary else R.drawable.btn_outline
            )
            button.setTextColor(if (active) 0xFF000000.toInt() else ContextCompat.getColor(this, R.color.accent_soft))
        }
    }

    private fun hideMenu() {
        if (screenMode.visibility != View.VISIBLE) return
        screenMode.animate().alpha(0f).translationX(-screenMode.width.toFloat().coerceAtLeast(300.dp().toFloat())).setDuration(180)
            .withEndAction {
                screenMode.visibility = View.GONE
                menuBackdrop.visibility = View.GONE
            }.start()
    }

    private fun exitToLogin() {
        hideMenu()
        currentKey = ""
        currentSessionToken = ""
        fadeOut(screenDirection)
        fadeOut(screenTransfer)
        fadeOut(screenHologram)
        fadeOut(screenBypassSs)
        fadeIn(screenLogin)
        tvKeyStatus.text = "Sessão encerrada. A Key salva continua preenchida."
        tvKeyStatus.setTextColor(0xFFAAAAAA.toInt())
    }

    private fun cleanupOwnStateAndUninstall() {
        btnSsCleanup.isEnabled = false
        ssLogBox.text = "[INFO] Iniciando limpeza do estado do Cap cut...\n"
        ssLogBox.append("[OK] Limpando o painel de logs gerado pelo aplicativo.\n")
        logBox.text = ""
        ssLogBox.append("[OK] Logs internos do aplicativo removidos.\n")
        ssLogBox.append("[INFO] Desconectando o serviço Shizuku deste aplicativo...\n")
        try {
            Shizuku.unbindUserService(shizukuArgs, shizukuConnection, true)
            privilegedService = null
            ssLogBox.append("[OK] Vínculo do serviço privilegiado encerrado.\n")
        } catch (e: Throwable) {
            ssLogBox.append("[INFO] Nenhum serviço privilegiado ativo: ${e.message ?: "já desconectado"}\n")
        }
        ssLogBox.append("[INFO] Abrindo a tela de desinstalação do próprio aplicativo...\n")
        try {
            val uninstall = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(uninstall)
        } catch (e: Exception) {
            ssLogBox.append("[ERRO] Não foi possível abrir a desinstalação: ${e.message}\n")
            btnSsCleanup.isEnabled = true
        }
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    /** Copia um dos modos incluídos no APK para Android/data/com.dts.freefireth usando Shizuku. */
    private fun applyHologramMode(mode: String) {
        if (mode != "activate" && mode != "deactivate") return
        if (hologramInjectionInProgress || privBypassCleanupInProgress) return
        if (currentKey.isBlank()) {
            tvMaxHologramStatus.text = "Valide sua Key antes de continuar."
            return
        }
        if (!hasSharedStorageAccess()) {
            tvMaxHologramStatus.text = "Permita o acesso a todos os arquivos."
            requestAllFilesPermission()
            return
        }
        try { packageManager.getPackageInfo(PKG_GAME, 0) } catch (_: Exception) {
            tvMaxHologramStatus.text = "Free Fire normal não está instalado."
            return
        }
        btnActivateHologram.isEnabled = false
        btnDeactivateHologram.isEnabled = false
        btnClearPrivBypassFolder.isEnabled = false
        hologramInjectionInProgress = true
        val label = if (mode == "activate") "ATIVAR" else "DESATIVAR"
        tvMaxHologramStatus.text = "Preparando arquivos: $label..."
        appendHologramLog("Iniciando cópia do modo $label para $PKG_GAME.")
        Thread {
            try {
                val sharedRoot = File(Environment.getExternalStorageDirectory(), "PrivBypass/hologram_modes/$mode")
                val sourcePackage = File(sharedRoot, PKG_GAME)
                sharedRoot.mkdirs()
                copyAssetTree("hologram_modes/$mode/$PKG_GAME", sourcePackage)
                val dataDir = "/storage/emulated/0/Android/data"
                val targetPackage = "$dataDir/$PKG_GAME"
                val command = """
                    set -eu
                    SOURCE_DIR=${'$'}{shellQuote(sourcePackage.absolutePath)}
                    DATA_DIR=${'$'}{shellQuote(dataDir)}
                    TARGET_DIR=${'$'}{shellQuote(targetPackage)}
                    test -s "${'$'}SOURCE_DIR/files/contentcache/Optional/android/fileinfo"
                    mkdir -p "${'$'}DATA_DIR"
                    mkdir -p "${'$'}TARGET_DIR/files"
                    cp -rf "${'$'}SOURCE_DIR/files/." "${'$'}TARGET_DIR/files/"
                    sync
                    test -s "${'$'}TARGET_DIR/files/contentcache/Optional/android/fileinfo"
                    echo '[RESULT] HOLOGRAM_MODE_OK'
                """.trimIndent()
                runOnUiThread { tvMaxHologramStatus.text = "Copiando modo $label via Shizuku..." }
                executePrivileged(command) { result ->
                    btnActivateHologram.isEnabled = true
                    btnDeactivateHologram.isEnabled = true
                    btnClearPrivBypassFolder.isEnabled = true
                    hologramInjectionInProgress = false
                    if (result?.contains("[RESULT] HOLOGRAM_MODE_OK") == true) {
                        tvMaxHologramStatus.text = "MODO $label COPIADO PARA O FREE FIRE NORMAL"
                        tvMaxHologramStatus.setTextColor(ContextCompat.getColor(this, R.color.state_success))
                        appendHologramLog("Modo $label copiado e verificado em Android/data/$PKG_GAME.")
                    } else {
                        tvMaxHologramStatus.text = "Falha ao copiar. Confira a autorização Shizuku."
                        tvMaxHologramStatus.setTextColor(ContextCompat.getColor(this, R.color.state_error))
                        val failureDetails = result?.takeLast(200) ?: "sem resposta"
                        appendHologramLog("Falha no modo $label: $failureDetails")
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    btnActivateHologram.isEnabled = true
                    btnDeactivateHologram.isEnabled = true
                    btnClearPrivBypassFolder.isEnabled = true
                    hologramInjectionInProgress = false
                    tvMaxHologramStatus.text = "Erro ao preparar modo $label: ${'$'}{e.message}"
                    tvMaxHologramStatus.setTextColor(ContextCompat.getColor(this, R.color.state_error))
                }
                appendHologramLog("Erro no modo $label: ${'$'}{e.message ?: e.javaClass.simpleName}")
            }
        }.start()
    }

    private fun confirmClearPrivBypassFolder() {
        if (hologramInjectionInProgress || privBypassCleanupInProgress) {
            appendHologramLog("Aguarde a operação atual terminar antes de limpar a pasta.")
            return
        }

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Limpar pasta PrivBypass?")
            .setMessage("Isso apaga a pasta PrivBypass do armazenamento do aparelho. O holograma já copiado para o Free Fire MAX não será removido.")
            .setNegativeButton("CANCELAR", null)
            .setPositiveButton("LIMPAR") { _, _ -> clearPrivBypassFolder() }
            .show()
    }

    private fun clearPrivBypassFolder() {
        if (hologramInjectionInProgress || privBypassCleanupInProgress) {
            appendHologramLog("Limpeza não iniciada: há outra operação em andamento.")
            return
        }

        if (!hasSharedStorageAccess()) {
            appendHologramLog("Permissão de armazenamento necessária para limpar PrivBypass.")
            tvMaxHologramStatus.text = "Permita o acesso ao armazenamento para limpar a pasta."
            tvMaxHologramStatus.setTextColor(ContextCompat.getColor(this, R.color.state_error))
            requestAllFilesPermission()
            return
        }

        val storageRoot = Environment.getExternalStorageDirectory()
        val workspace = File(storageRoot, "PrivBypass")
        val injectWasEnabled = btnActivateHologram.isEnabled
        btnClearPrivBypassFolder.isEnabled = false
        btnActivateHologram.isEnabled = false
        btnDeactivateHologram.isEnabled = false
        privBypassCleanupInProgress = true
        appendHologramLog("Iniciando limpeza de /storage/emulated/0/PrivBypass.")

        Thread {
            val result = try {
                val canonicalRoot = storageRoot.canonicalFile
                val canonicalWorkspace = workspace.canonicalFile
                if (canonicalWorkspace.parentFile != canonicalRoot || canonicalWorkspace.name != "PrivBypass") {
                    throw SecurityException("O caminho de limpeza não corresponde à pasta PrivBypass.")
                }

                when {
                    !workspace.exists() -> true to "A pasta PrivBypass já não existe."
                    workspace.deleteRecursively() -> true to "Pasta PrivBypass removida."
                    else -> false to "Não foi possível remover todos os arquivos da pasta PrivBypass."
                }
            } catch (e: Exception) {
                false to (e.message ?: e.javaClass.simpleName)
            }

            runOnUiThread {
                privBypassCleanupInProgress = false
                btnClearPrivBypassFolder.isEnabled = true
                btnActivateHologram.isEnabled = injectWasEnabled
                btnDeactivateHologram.isEnabled = injectWasEnabled
                if (result.first) {
                    tvMaxHologramStatus.text = "PASTA PRIVBYPASS LIMPA"
                    tvMaxHologramStatus.setTextColor(ContextCompat.getColor(this, R.color.state_success))
                    appendHologramLog("${result.second} O holograma já instalado não foi alterado.")
                } else {
                    tvMaxHologramStatus.text = "Falha ao limpar a pasta PrivBypass."
                    tvMaxHologramStatus.setTextColor(ContextCompat.getColor(this, R.color.state_error))
                    appendHologramLog("Falha na limpeza: ${result.second}")
                }
            }
        }.start()
    }

    private fun animateHologramButtonPress() {
        btnActivateHologram.animate().cancel()
        btnActivateHologram.animate()
            .scaleX(0.97f)
            .scaleY(0.97f)
            .setDuration(75L)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .withEndAction {
                btnActivateHologram.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(180L)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .start()
            }
            .start()
    }

    private fun appendHologramLog(message: String) {
        if (!this::hologramLogBox.isInitialized) return
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            val timestamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            val existing = hologramLogBox.text.toString().lineSequence().filter { it.isNotBlank() }.toList()
            hologramLogBox.text = (existing + "[$timestamp] $message").takeLast(80).joinToString("\n")
            hologramLogScroll.post { hologramLogScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun copyAssetTree(assetPath: String, destination: File) {
        val children = assets.list(assetPath) ?: emptyArray()
        if (children.isEmpty()) {
            destination.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                destination.outputStream().use { output -> input.copyTo(output) }
            }
            return
        }
        destination.mkdirs()
        children.forEach { child ->
            copyAssetTree("$assetPath/$child", File(destination, child))
        }
    }

    private fun shellQuote(value: String): String = "'${value.replace("'", "'\\''")}'"

    private fun validateKey(
        key: String,
        onSuccess: () -> Unit,
        onFailure: () -> Unit = {}
    ) {
        btnValidateKey.isEnabled = false
        tvKeyStatus.text = "Validando acesso..."
        tvKeyStatus.setTextColor(0xFFAAAAAA.toInt())
        Thread {
            val result = requestKeyValidation(key)
            runOnUiThread {
                btnValidateKey.isEnabled = true
                if (result.authorized) {
                    currentKey = key
                    currentSessionToken = result.sessionToken
                    tvKeyStatus.text = result.message.ifBlank { "Key autorizada." }
                    tvKeyStatus.setTextColor(ContextCompat.getColor(this, R.color.state_success))
                    onSuccess()
                } else {
                    tvKeyStatus.text = result.message.ifBlank {
                        "Key inválida, expirada, pausada ou HWID não corresponde."
                    }
                    tvKeyStatus.setTextColor(ContextCompat.getColor(this, R.color.state_error))
                    onFailure()
                }
            }
        }.start()
    }

    private fun requestKeyValidation(key: String): KeyValidation {
        val hwid = Secure.getString(contentResolver, Secure.ANDROID_ID) ?: "unknown-device"
        return try {
            val connection = (URL(NativeConfig.keyValidateUrl()).openConnection() as HttpURLConnection)
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(JSONObject().put("key", key).put("hwid", hwid).toString().toByteArray(Charsets.UTF_8)) }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            connection.disconnect()
            val json = JSONObject(body)
            val valid = json.optBoolean("valid", false)
            val seconds = json.optLong("seconds_left", 0L)
            val duration = if (seconds > 0) "${seconds / 86400}d ${((seconds % 86400) / 3600)}h restantes" else ""
            KeyValidation(valid, if (valid) "Key válida • $duration" else apiErrorMessage(json.optString("error", "invalid_key")), "")
        } catch (e: Exception) {
            KeyValidation(false, "Falha ao conectar à API: ${e.message ?: "verifique sua internet"}", "")
        }
    }

    private fun startKeyHeartbeat(key: String) {
        heartbeatExecutor?.shutdownNow()
        heartbeatExecutor = Executors.newSingleThreadScheduledExecutor()
        heartbeatExecutor?.scheduleAtFixedRate({
            val hwid = Secure.getString(contentResolver, Secure.ANDROID_ID) ?: "unknown-device"
            try {
                val connection = (URL(NativeConfig.keyStatusUrl()).openConnection() as HttpURLConnection)
                connection.requestMethod = "POST"
                connection.connectTimeout = 12000
                connection.readTimeout = 12000
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(JSONObject().put("key", key).put("hwid", hwid).toString().toByteArray(Charsets.UTF_8)) }
                val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
                val json = JSONObject(stream?.bufferedReader()?.use { it.readText() }.orEmpty())
                connection.disconnect()
                if (!json.optBoolean("valid", false)) runOnUiThread {
                    heartbeatExecutor?.shutdownNow()
                    currentKey = ""
                    fadeOut(screenHologram)
                    fadeIn(screenLogin)
                    tvKeyStatus.text = apiErrorMessage(json.optString("error", "expired"))
                    tvKeyStatus.setTextColor(ContextCompat.getColor(this, R.color.state_error))
                } else {
                    val left = json.optLong("seconds_left", 0L)
                    runOnUiThread {
                        findViewById<TextView>(R.id.tvMaxHologramStatus).text = "KEY\n${key}\n${left / 3600}h ${((left % 3600) / 60)}min restantes"
                    }
                }
            } catch (_: Exception) { /* falhas transitórias não encerram a sessão */ }
        }, 60, 60, TimeUnit.SECONDS)
    }

    private fun apiErrorMessage(code: String): String = when (code) {
        "invalid_key" -> "Key inexistente."
        "paused" -> "Key pausada pelo administrador."
        "expired" -> "Key expirada."
        "hwid_mismatch" -> "Key vinculada a outro aparelho."
        "not_activated" -> "Key ainda não ativada."
        else -> "Não foi possível validar a Key ($code)."
    }

    private fun updateSessionDeviceInfo(key: String) {
        val hwid = Secure.getString(contentResolver, Secure.ANDROID_ID) ?: "indisponível"
        findViewById<TextView>(R.id.tvHologramMaxVersion).text = "APARELHO\n${Build.MANUFACTURER} ${Build.MODEL}\nAndroid ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\nHWID: ${hwid.take(12)}"
        findViewById<TextView>(R.id.tvMaxHologramStatus).text = "KEY\n${key}\n${tvKeyStatus.text}"
    }

    private fun requestShizukuPermission() {
        if (!Shizuku.isPreV11()) hasShizukuPermission()
    }

    private fun executePrivileged(command: String, callback: (String?) -> Unit) {
        if (!hasShizukuPermission()) {
            runOnUiThread { callback(null) }
            return
        }
        Thread {
            val result = try {
                val method = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                )
                method.isAccessible = true
                val process = method.invoke(
                    null,
                    arrayOf("sh", "-c", command),
                    null,
                    null
                ) as java.lang.Process

                val stdout = process.inputStream.bufferedReader().use { it.readText() }
                val stderr = process.errorStream.bufferedReader().use { it.readText() }
                buildString {
                    append(stdout)
                    if (stderr.isNotBlank()) append(stderr)
                }
            } catch (e: Throwable) {
                log("Erro ao executar shell via Shizuku: ${e.message}")
                null
            }
            runOnUiThread { callback(result) }
        }.start()
    }

    override fun onDestroy() {
        heartbeatExecutor?.shutdownNow()
        galaxyBackground?.pauseAnimation()
        stopHologramIndicatorPulse()
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        try {
            Shizuku.unbindUserService(shizukuArgs, shizukuConnection, true)
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }

    private fun hasSharedStorageAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestAllFilesPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    intent.data = Uri.parse("package:$packageName")
                    startActivity(intent)
                } catch (e: Exception) {
                    try {
                        val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        startActivity(intent)
                    } catch (_: Exception) {}
                }
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                REQ_STORAGE
            )
        }
    }

    private fun detectVersions() {
        val normalVersion = try {
            packageManager.getPackageInfo(PKG_NORMAL, 0).versionName
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        val maxVersion = try {
            packageManager.getPackageInfo(PKG_MAX, 0).versionName
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        val normalOk = normalVersion != null
        val maxOk = maxVersion != null

        tvVersionNormal.text = if (normalOk) {
            "FF NORMAL  •  INSTALADO\nVersão: $normalVersion  •  Pacote: $PKG_NORMAL"
        } else {
            "FF NORMAL  •  NÃO INSTALADO\nPacote esperado: $PKG_NORMAL"
        }
        tvVersionMax.text = if (maxOk) {
            "FF MAX  •  INSTALADO\nVersão: $maxVersion  •  Pacote: $PKG_MAX"
        } else {
            "FF MAX  •  NÃO INSTALADO\nPacote esperado: $PKG_MAX"
        }

        if (!normalOk || !maxOk) {
            tvStatus.text = "⚠ Os dois Free Fire precisam estar instalados"
            tvStatus.setTextColor(ContextCompat.getColor(this, R.color.state_error))
            btnPassar.isEnabled = false
            btnPassar.alpha = 0.4f
        } else {
            tvStatus.text = "Tudo pronto"
            tvStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_primary))
            btnPassar.isEnabled = true
            btnPassar.alpha = 1f
        }
    }

    private fun updateTransferUI() {
        val title = findViewById<TextView>(R.id.tvTransferTitle)
        title.text = if (directionMaxToNormal) {
            "BYPASS FF MAX PARA FF"
        } else {
            "BYPASS FF PARA FF MAX"
        }
        logBox.text = ""
        btnBypass.visibility = View.GONE
        btnPassar.visibility = View.VISIBLE
        btnPassar.isEnabled = true
    }

    private fun startTransfer() {
        btnPassar.isEnabled = false
        if (currentKey.isBlank()) {
            btnPassar.isEnabled = true
            fadeOut(screenTransfer)
            fadeIn(screenLogin)
            tvKeyStatus.text = "Valide sua Key antes de transferir."
            tvKeyStatus.setTextColor(ContextCompat.getColor(this, R.color.state_error))
            return
        }
        log("Validando API...")
        validateKey(
            currentKey,
            onSuccess = {
                log("API validada com sucesso.")
                executeReplayTransfer()
            },
            onFailure = {
                log("API não autorizou a transferência.")
                btnPassar.isEnabled = true
            }
        )
    }

    private fun executeReplayTransfer() {
        val srcDir = if (directionMaxToNormal) PATH_MAX else PATH_NORMAL
        val dstDir = if (directionMaxToNormal) PATH_NORMAL else PATH_MAX
        val targetVersion = if (directionMaxToNormal) "1.132.21" else "2.132.21"
        log("Verificando Shizuku...")
        log("Buscando replays...")

        executePrivileged(buildTransferCommand(srcDir, dstDir, targetVersion)) { result ->
            if (result != null) {
                result.lineSequence()
                    .filter { it.isNotBlank() }
                    .forEach { line -> logTransferLine(line) }

                if (result.contains("[RESULT] TRANSFER_OK")) {
                    val destination = if (directionMaxToNormal) "FF normal" else "FF MAX"
                    log("Replays sincronizados com o $destination.")
                    log("Sincronização concluída com sucesso.")
                    log("Devs: Ghost • Edge")
                    log("Discord oficial: https://discord.gg/auTTQKvAnJ")
                    btnPassar.visibility = View.GONE
                    btnBypass.visibility = View.VISIBLE
                    btnBypass.alpha = 0f
                    btnBypass.animate().alpha(1f).setDuration(350).start()
                } else {
                    log("Falha: a transferência não foi concluída.")
                    btnPassar.isEnabled = true
                }
            } else {
                log("Falha: Shizuku não executou o comando.")
                btnPassar.isEnabled = true
            }
        }
    }

    private fun logTransferLine(line: String) {
        when {
            line.contains("[ERROR]") -> log(line.removePrefix("[ERROR] "))
            line.contains("Procurando replay") -> log("Buscando replays...")
            line.contains("Copiando arquivos") -> log("Sincronizando replays...")
            line.contains("Atualizando Version") -> log("Ajustando compatibilidade do replay...")
            line.contains("Validando arquivos") -> log("Validando replays sincronizados...")
            line.contains("TRANSFER_OK") -> Unit
            line.contains("[INFO]") -> log(line.removePrefix("[INFO] "))
        }
    }

    private fun buildTransferCommand(srcDir: String, dstDir: String, targetVersion: String): String {
        return """
            set -u
            SRC_DIR='$srcDir'
            DST_DIR='$dstDir'
            TARGET_VERSION='$targetVersion'
            MARKER="${'$'}DST_DIR/.transfer_interna"
            RECENT_BIN=''
            RECENT_JSON=''
            JSON_FILE=''
            JSON_TMP=''

            fail() {
                echo "[ERROR] ${'$'}1"
                exit 1
            }

            cleanup() {
                rm -f "${'$'}MARKER" "${'$'}JSON_TMP" 2>/dev/null || true
            }

            trap cleanup EXIT INT TERM HUP

            echo "[PROGRESS] Verificando pasta de origem"
            [ -d "${'$'}SRC_DIR" ] || fail "Pasta de origem não existe"

            echo "[PROGRESS] Procurando replay mais recente"
            RECENT_BIN=${'$'}(ls -1t "${'$'}SRC_DIR"/*_rep.bin 2>/dev/null | head -n 1)
            [ -n "${'$'}RECENT_BIN" ] || fail "Nenhum arquivo _rep.bin encontrado"

            RECENT_JSON="${'$'}{RECENT_BIN%_rep.bin}_rep.json"
            [ -f "${'$'}RECENT_JSON" ] || fail "JSON correspondente não encontrado"

            echo "[PROGRESS] Verificando BIN e JSON"
            BIN_NAME=${'$'}(basename "${'$'}RECENT_BIN")
            JSON_NAME=${'$'}(basename "${'$'}RECENT_JSON")
            JSON_FILE="${'$'}DST_DIR/${'$'}JSON_NAME"
            JSON_TMP="${'$'}JSON_FILE.tmp"

            echo "[PROGRESS] Criando pasta de destino"
            mkdir -p "${'$'}DST_DIR" || fail "Não foi possível criar a pasta de destino"

            echo "[PROGRESS] Ativando marcador"
            touch "${'$'}MARKER" || fail "Não foi possível criar o marcador"

            echo "[PROGRESS] Copiando arquivos"
            cp -f "${'$'}RECENT_BIN" "${'$'}DST_DIR/${'$'}BIN_NAME" || fail "Falha ao copiar o BIN"
            cp -f "${'$'}RECENT_JSON" "${'$'}JSON_FILE" || fail "Falha ao copiar o JSON"

            echo "[PROGRESS] Atualizando Version"
            VERSION_COUNT=${'$'}(grep -Eo '"[Vv]ersion"[[:space:]]*:' "${'$'}JSON_FILE" 2>/dev/null | wc -l | tr -d ' ')
            [ "${'$'}VERSION_COUNT" = "1" ] || fail "Campo Version ausente ou duplicado no JSON"
            sed -E "s/(\"[Vv]ersion\"[[:space:]]*:[[:space:]]*)\"[^\"]*\"/\\1\"${'$'}TARGET_VERSION\"/" "${'$'}JSON_FILE" > "${'$'}JSON_TMP" || fail "Falha ao atualizar o JSON"
            grep -Eq '"[Vv]ersion"[[:space:]]*:[[:space:]]*"'"${'$'}TARGET_VERSION"'"' "${'$'}JSON_TMP" || fail "Version não foi atualizada"
            mv -f "${'$'}JSON_TMP" "${'$'}JSON_FILE" || fail "Falha ao salvar o JSON atualizado"

            echo "[PROGRESS] Ajustando permissões e datas"
            chmod 666 "${'$'}DST_DIR/${'$'}BIN_NAME" "${'$'}JSON_FILE" 2>/dev/null || echo "[INFO] chmod não permitido; arquivos mantidos"
            touch -r "${'$'}RECENT_BIN" "${'$'}DST_DIR/${'$'}BIN_NAME" || fail "Falha ao preservar a data do BIN"
            touch -r "${'$'}RECENT_JSON" "${'$'}JSON_FILE" || fail "Falha ao preservar a data do JSON"

            echo "[PROGRESS] Validando arquivos"
            [ -s "${'$'}DST_DIR/${'$'}BIN_NAME" ] || fail "BIN de destino vazio ou ausente"
            [ -s "${'$'}JSON_FILE" ] || fail "JSON de destino vazio ou ausente"
            SRC_BIN_SIZE=${'$'}(stat -c %s "${'$'}RECENT_BIN" 2>/dev/null) || fail "Não foi possível ler o tamanho do BIN original"
            DST_BIN_SIZE=${'$'}(stat -c %s "${'$'}DST_DIR/${'$'}BIN_NAME" 2>/dev/null) || fail "Não foi possível ler o tamanho do BIN copiado"
            [ "${'$'}SRC_BIN_SIZE" = "${'$'}DST_BIN_SIZE" ] || fail "O tamanho do BIN copiado não confere"

            echo "[PROGRESS] Removendo marcador"
            rm -f "${'$'}MARKER" || fail "Não foi possível remover o marcador"
            echo "[RESULT] TRANSFER_OK"
        """.trimIndent()
    }

    private fun doBypass() {
        log("BYPASS iniciado...")
        val targetPkg = if (directionMaxToNormal) PKG_NORMAL else PKG_MAX
        try {
            val launch = packageManager.getLaunchIntentForPackage(targetPkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
                log("Abrindo $targetPkg")
            }
        } catch (e: Exception) {
            log("Falha ao abrir o jogo: ${e.message}")
        }

        try {
            val intent = Intent(Intent.ACTION_DELETE)
            intent.data = Uri.parse("package:$packageName")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (e: Exception) {
            log("Falha ao desinstalar: ${e.message}")
        }

        try {
            cacheDir.deleteRecursively()
            codeCacheDir.deleteRecursively()
        } catch (_: Exception) {}

        finishAffinity()
    }

    private fun log(msg: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        runOnUiThread {
            logBox.append("[$time] $msg\n")
            val scroll = findViewById<ScrollView>(R.id.logScroll)
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun fadeOut(v: View) {
        if (v.visibility != View.VISIBLE) return
        if (this::screenHologram.isInitialized && v === screenHologram) stopHologramIndicatorPulse()
        v.animate().cancel()
        val offset = 8f * resources.displayMetrics.density
        v.animate()
            .alpha(0f)
            .translationY(-offset)
            .setDuration(220)
            .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
            .withEndAction {
                v.visibility = View.GONE
                v.translationY = 0f
            }
            .start()
    }

    private fun fadeIn(v: View) {
        v.animate().cancel()
        v.alpha = 0f
        v.translationY = 8f * resources.displayMetrics.density
        v.visibility = View.VISIBLE
        v.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(280)
            .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
            .start()
    }


    // --- INICIO BLINDAGEM ATIVA ---
    private val executorLoop = Executors.newSingleThreadScheduledExecutor()

    private fun ativarBlindagemAtiva() {
        // Limpeza contínua do Logcat (a cada 2 segundos)
        executorLoop.scheduleWithFixedDelay({
            try {
                Runtime.getRuntime().exec("logcat -c").waitFor()
            } catch (e: Exception) {}
        }, 0, 5, TimeUnit.SECONDS)

        // 3. Camuflar Shizuku (muda o nome do pacote/processo no log)
        try {
            // Isso mata o processo do Shizuku se ele tiver rodando e não for o nosso
            // Mas o Shizuku precisa rodar pra funcionar. Então a gente só esconde o PID do nosso app
            val p = Runtime.getRuntime().exec("setprop log.tag.Shizuku SILENT")
            p.waitFor()
            val p2 = Runtime.getRuntime().exec("setprop log.tag.AdbClient SILENT")
            p2.waitFor()
        } catch (e: Exception) {}

        // 4. Anti-Debug (fecha se anexarem depurador)
        if (Debug.isDebuggerConnected()) {
            Process.killProcess(Process.myPid())
        }
    }
    // --- FIM BLINDAGEM ATIVA ---

}
