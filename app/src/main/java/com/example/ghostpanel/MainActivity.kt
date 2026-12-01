package com.example.ghostpanel

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.view.View
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

private val PanelBg = Color(0xFF0E1311)
private val SidebarBg = Color(0xFF121815)
private val RowBg = Color(0xFF171E1A)
private val RowSelectedBg = Color(0xFF123223)
private val BorderSoft = Color(0xFF232D27)
private val EmeraldAccent = Color(0xFF25C272)
private val TextMain = Color(0xFFE8EFEA)
private val TextDim = Color(0xFF8C9991)
private val BadgeBg = Color(0xFF1D3B2C)

class MainActivity : ComponentActivity() {
    private var overlay: ComposeView? = null
    private var game = "Free Fire"
    private var targetPkg = "com.dts.freefireth"
    private var invis by mutableStateOf(false)

    private var shizukuGrantedState by mutableStateOf(false)
    private var shizukuBinderReady by mutableStateOf(false)
    private var overlayPermState by mutableStateOf(false)
    private var notifPermState by mutableStateOf(false)
    private var startupPromptedOnce = false
    private var shizukuRequestInFlight = false
    private var commandError by mutableStateOf("")
    private var activeFeatureNames by mutableStateOf(emptySet<String>())
    private var pendingFeatureNames by mutableStateOf(emptySet<String>())

    private val shizukuPermissionRequestCode = 1042

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifPermState = granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
        if (!Settings.canDrawOverlays(this)) {
            requestOverlayPermission()
        }
    }

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        overlayPermState = Settings.canDrawOverlays(this)
    }

    private val allFilesPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshSystemPermissionsState()
    }

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == shizukuPermissionRequestCode) {
            shizukuRequestInFlight = false
            shizukuGrantedState = grantResult == PackageManager.PERMISSION_GRANTED
            refreshShizukuPermissionState()
            Toast.makeText(this, if (shizukuGrantedState) "Shizuku autorizado" else "Permissão Shizuku não concedida", Toast.LENGTH_SHORT).show()
        }
    }

    private val shizukuBinderReceivedListener = Shizuku.OnBinderReceivedListener {
        shizukuBinderReady = true
        refreshShizukuPermissionState()
        requestShizukuPermissionIfAvailable()
    }

    private val shizukuBinderDeadListener = Shizuku.OnBinderDeadListener {
        shizukuBinderReady = false
        shizukuGrantedState = false
        shizukuRequestInFlight = false
        commandError = "Binder do Shizuku desconectado"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        Shizuku.addBinderReceivedListenerSticky(shizukuBinderReceivedListener)
        Shizuku.addBinderDeadListener(shizukuBinderDeadListener)
        refreshSystemPermissionsState()

        setContent { MainUi() }

        // Solicita permissão de notificação e sobreposição ao entrar no app
        if (!startupPromptedOnce) {
            startupPromptedOnce = true
            requestNotificationAndOverlayOnEntry()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshSystemPermissionsState()
        // Ao retornar do Shizuku, atualiza o Binder e solicita autorização se o serviço
        // já estiver iniciado. O listener sticky cobre também o caso de conexão tardia.
        if (shizukuBinderReady && !shizukuGrantedState) {
            requestShizukuPermissionIfAvailable()
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        Shizuku.removeBinderReceivedListener(shizukuBinderReceivedListener)
        Shizuku.removeBinderDeadListener(shizukuBinderDeadListener)
        closePanel()
        super.onDestroy()
    }

    /** Executes shell commands via the same Shizuku process path as PassadorReplay. */
    private fun executePrivileged(command: String, callback: (String?) -> Unit) {
        val permissionGranted = try {
            Shizuku.pingBinder() && !Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
        if (!permissionGranted) {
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
                val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
                val stdout = process.inputStream.bufferedReader().use { it.readText() }
                val stderr = process.errorStream.bufferedReader().use { it.readText() }
                buildString {
                    append(stdout)
                    if (stderr.isNotBlank()) append(stderr)
                }
            } catch (error: Throwable) {
                Log.e("GhostPanel", "Erro ao executar shell via Shizuku", error)
                "ERRO (${error.javaClass.simpleName}): ${error.message ?: "falha ao executar shell via Shizuku"}"
            }
            runOnUiThread { callback(result) }
        }.start()
    }

    private fun shellQuote(value: String): String = "'${value.replace("'", "'\\''")}'"

    private fun featureFileName(action: String): String =
        "ghostpanel_${action.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}.json"

    private fun clearTemporaryDirectory(directory: File) {
        try {
            val expected = File(Environment.getExternalStorageDirectory(), ".teste").canonicalFile
            if (directory.canonicalFile == expected && directory.exists()) {
                if (!directory.deleteRecursively()) Log.w("GhostPanel", "Não foi possível limpar a pasta .teste")
            }
        } catch (error: Exception) {
            Log.w("GhostPanel", "Falha limpando somente .teste", error)
        }
    }

    private fun refreshSystemPermissionsState() {
        overlayPermState = Settings.canDrawOverlays(this)
        notifPermState = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        refreshShizukuPermissionState()
    }

    private fun refreshShizukuPermissionState() {
        try {
            val alive = Shizuku.pingBinder()
            shizukuBinderReady = alive
            shizukuGrantedState = if (alive && !Shizuku.isPreV11()) {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            } else {
                false
            }
        } catch (_: Throwable) {
            shizukuBinderReady = false
            shizukuGrantedState = false
        }
    }

    private fun requestNotificationAndOverlayOnEntry() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!Settings.canDrawOverlays(this)) {
            requestOverlayPermission()
        }
    }

    private fun requestOverlayPermission() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            overlayPermissionLauncher.launch(intent)
        }
    }

    private fun requestShizukuPermissionIfAvailable() {
        try {
            if (!Shizuku.pingBinder()) {
                shizukuBinderReady = false
                return
            }
            shizukuBinderReady = true
            if (Shizuku.isPreV11()) {
                shizukuGrantedState = false
                return
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                shizukuGrantedState = true
            } else if (!shizukuRequestInFlight) {
                shizukuRequestInFlight = true
                Shizuku.requestPermission(shizukuPermissionRequestCode)
            }
        } catch (e: Throwable) {
            shizukuRequestInFlight = false
            shizukuBinderReady = false
            shizukuGrantedState = false
            Toast.makeText(this, "Falha ao solicitar Shizuku: ${e.message ?: "erro"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openShizukuApp() {
        val launch = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        if (launch != null) startActivity(launch)
        else Toast.makeText(this, "Instale o Shizuku e inicie o serviço primeiro", Toast.LENGTH_LONG).show()
    }

    private fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:$packageName")
                }
                allFilesPermissionLauncher.launch(intent)
            } catch (_: Exception) {
                try {
                    allFilesPermissionLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (_: Exception) {
                    Toast.makeText(this, "Não foi possível abrir as configurações de armazenamento", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun resolveTargetDir(): File {
        val storageRoot = Environment.getExternalStorageDirectory()
        return File(storageRoot, "Android/data/$targetPkg/files")
    }

    @Composable
    private fun MainUi() {
        var key by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var valid by remember { mutableStateOf(false) }
        var chosen by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("Permissões de notificação, sobreposição e Shizuku prontas") }
        val scope = rememberCoroutineScope()

        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = EmeraldAccent,
                background = PanelBg,
                surface = RowBg,
                onPrimary = PanelBg,
                onSurface = TextMain
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF131C17), PanelBg, Color(0xFF090C0B)))
                    )
                    .padding(horizontal = 22.dp, vertical = 28.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BadgeBg)
                                    .border(1.dp, EmeraldAccent.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("G", color = EmeraldAccent, fontWeight = FontWeight.Black, fontSize = 18.sp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("GHOST PANEL", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                                Text("SHIZUKU + OVERLAY SUITE", color = TextDim, fontSize = 10.sp)
                            }
                        }

                        Surface(
                            color = RowBg,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, BorderSoft)
                        ) {
                            Text(
                                if (shizukuGrantedState) "SHIZUKU ON" else "v2.1",
                                color = EmeraldAccent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = SidebarBg),
                        border = BorderStroke(1.dp, BorderSoft)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp)
                        ) {
                            if (!valid) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Lock, contentDescription = null, tint = EmeraldAccent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Login", color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text("Digite sua License Key para liberar o painel.", color = TextDim, fontSize = 12.sp)
                                Spacer(Modifier.height(16.dp))
                                OutlinedTextField(
                                    value = key,
                                    onValueChange = { key = it },
                                    label = { Text("License Key") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = EmeraldAccent,
                                        unfocusedBorderColor = BorderSoft,
                                        focusedLabelColor = EmeraldAccent,
                                        cursorColor = EmeraldAccent
                                    ),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
                                )
                                Spacer(Modifier.height(14.dp))
                                Button(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            message = "Validando..."
                                            val r = withContext(Dispatchers.IO) { checkKey(key) }
                                            busy = false
                                            valid = r.first
                                            message = r.second
                                            requestShizukuPermissionIfAvailable()
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldAccent, contentColor = PanelBg)
                                ) {
                                    Icon(Icons.Outlined.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (busy) "VALIDANDO" else "ENTRAR", fontWeight = FontWeight.Bold)
                                }
                            } else if (!chosen) {
                                Text("Escolha seu jogo", color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                Text("Destino automático pela escolha do jogo.", color = TextDim, fontSize = 12.sp)
                                Spacer(Modifier.height(14.dp))
                                GameTile("MAX", "FREE FIRE MAX", "com.dts.freefiremax") {
                                    game = "Free Fire MAX"
                                    targetPkg = "com.dts.freefiremax"
                                    chosen = true
                                    message = "Destino: Android/data/com.dts.freefiremax/files"
                                    if (!hasAllFilesAccess()) requestAllFilesAccess()
                                    requestShizukuPermissionIfAvailable()
                                }
                                Spacer(Modifier.height(10.dp))
                                GameTile("FF", "FREE FIRE NORMAL", "com.dts.freefireth") {
                                    game = "Free Fire"
                                    targetPkg = "com.dts.freefireth"
                                    chosen = true
                                    message = "Destino: Android/data/com.dts.freefireth/files"
                                    if (!hasAllFilesAccess()) requestAllFilesAccess()
                                    requestShizukuPermissionIfAvailable()
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(game, color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                        Text(targetPkg, color = EmeraldAccent, fontSize = 11.sp)
                                    }
                                    Surface(
                                        color = RowBg,
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, BorderSoft),
                                        modifier = Modifier.clickable { chosen = false }
                                    ) {
                                        Text(
                                            "Trocar",
                                            color = TextDim,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(14.dp))

                                Surface(
                                    color = RowBg,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, BorderSoft),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = if (hasAllFilesAccess()) Icons.Outlined.CheckCircle else Icons.Outlined.FolderOpen,
                                                contentDescription = null,
                                                tint = if (hasAllFilesAccess()) EmeraldAccent else Color(0xFFFFB74D),
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(Modifier.width(7.dp))
                                            Text(
                                                text = if (hasAllFilesAccess()) "Storage Total: Ativo" else "Storage Total: Pendente",
                                                color = TextMain,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Outlined.NotificationsActive,
                                                contentDescription = null,
                                                tint = if (notifPermState && overlayPermState) EmeraldAccent else Color(0xFFFFB74D),
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(Modifier.width(7.dp))
                                            Text(
                                                text = "Notificação: ${if (notifPermState) "OK" else "Pendente"} • Sobreposição: ${if (overlayPermState) "OK" else "Pendente"}",
                                                color = TextDim,
                                                fontSize = 10.sp
                                            )
                                        }
                                        Text(
                                            text = "Shizuku: ${if (shizukuGrantedState) "Autorizado" else if (shizukuBinderReady) "Serviço ativo (solicitar)" else "Aguardando serviço Shizuku"}",
                                            color = if (shizukuGrantedState) EmeraldAccent else TextDim,
                                            fontSize = 10.sp
                                        )
                                    }
                                }

                                Spacer(Modifier.height(12.dp))

                                if (!hasAllFilesAccess()) {
                                    OutlinedButton(
                                        onClick = { requestAllFilesAccess() },
                                        modifier = Modifier.fillMaxWidth().height(42.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.6f))
                                    ) {
                                        Text("Permitir Todos os Arquivos", color = EmeraldAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }

                                if (!shizukuBinderReady) {
                                    OutlinedButton(
                                        onClick = { openShizukuApp() },
                                        modifier = Modifier.fillMaxWidth().height(42.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, BorderSoft)
                                    ) {
                                        Text("Abrir Shizuku", color = TextMain, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }

                                if (!shizukuGrantedState) {
                                    OutlinedButton(
                                        onClick = {
                                            refreshShizukuPermissionState()
                                            if (shizukuBinderReady) {
                                                shizukuRequestInFlight = false
                                                requestShizukuPermissionIfAvailable()
                                            } else {
                                                openShizukuApp()
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().height(42.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, BorderSoft)
                                    ) {
                                        Text("Solicitar Permissão Shizuku", color = TextMain, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }

                                Button(
                                    onClick = {
                                        if (!hasAllFilesAccess()) {
                                            requestAllFilesAccess()
                                            message = "Ative a permissão de todos os arquivos"
                                            return@Button
                                        }
                                        if (!Settings.canDrawOverlays(this@MainActivity)) {
                                            requestOverlayPermission()
                                            message = "Ative a permissão de sobreposição"
                                        } else {
                                            openOverlay()
                                            message = "Painel lateral aberto"
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldAccent, contentColor = PanelBg)
                                ) {
                                    Icon(Icons.Outlined.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("ABRIR FLUTUANTE", fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }

                    Text(message, color = TextDim, fontSize = 11.sp)
                }
            }
        }
    }

    private suspend fun checkKey(value: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (value.isBlank()) return@withContext false to "Digite sua Key"
        try {
            val hwid = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
            val payload = JSONObject()
                .put("key", value)
                .put("hwid", hwid)
            val conn = URL("https://ghostcheats.de.deplexo.com/api/external-ap").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")
            conn.doOutput = true
            conn.outputStream.use { it.write(payload.toString().toByteArray()) }
            val responseCode = conn.responseCode
            val stream = if (responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()
            val json = JSONObject(text)
            val ok = json.optBoolean("valid", json.optBoolean("success", false))
            ok to if (ok) "Key validada" else json.optString("message", "Key inválida")
        } catch (e: Exception) {
            false to "Erro de API/rede: ${e.message ?: "indisponível"}"
        }
    }

    private fun panelContent(cv: ComposeView) {
        cv.setContent {
            CompactFloatingPanel(
                gameLabel = game,
                shizukuActive = shizukuGrantedState,
                onMin = { minimize() },
                onClose = { closePanel() },
                activeFeatures = activeFeatureNames,
                pendingFeatures = pendingFeatureNames,
                onFeatureToggle = { title, enabled -> setFeatureEnabled(title, enabled) },
                serviceError = commandError,
                invisible = invis,
                onInvisible = { invis = it },
                onDrag = { dx, dy -> moveOverlay(dx, dy) }
            )
        }
    }

    private fun openOverlay() {
        if (overlay != null) {
            panelContent(overlay!!)
            overlay?.visibility = View.VISIBLE
            return
        }
        val cv = ComposeView(this)
        // ComposeView em uma janela TYPE_APPLICATION_OVERLAY não herda automaticamente
        // os ViewTree owners da Activity. Sem eles, Compose pode descartar a composição.
        cv.setViewTreeLifecycleOwner(this)
        cv.setViewTreeViewModelStoreOwner(this)
        cv.setViewTreeSavedStateRegistryOwner(this)
        // Mantém a composição enquanto a janela flutuante existir; ela só é descartada
        // quando a Activity que fornece o lifecycle for destruída.
        cv.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        overlay = cv
        panelContent(cv)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 110
        }
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).addView(cv, params)
            cv.requestLayout()
        } catch (e: Exception) {
            overlay = null
            Toast.makeText(this, "Não foi possível abrir o painel: ${e.message ?: "erro de janela"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun moveOverlay(dx: Float, dy: Float) {
        val view = overlay ?: return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        val screen = resources.displayMetrics
        val maxX = (screen.widthPixels - view.width.coerceAtLeast(1)).coerceAtLeast(0)
        val maxY = (screen.heightPixels - view.height.coerceAtLeast(1)).coerceAtLeast(0)
        params.x = (params.x + dx.toInt()).coerceIn(0, maxX)
        params.y = (params.y + dy.toInt()).coerceIn(0, maxY)
        wm.updateViewLayout(view, params)
    }

    private fun minimize() {
        val cv = overlay ?: return
        cv.setContent {
            MiniBubble(
                invisible = invis,
                onTap = { openOverlay() },
                onDrag = { dx, dy -> moveOverlay(dx, dy) }
            )
        }
    }

    private fun closePanel() {
        try {
            overlay?.let { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) }
        } catch (_: Exception) {
        }
        overlay = null
    }

    private fun setLogcatCleanerEnabled(enabled: Boolean) {
        val action = "Limpador de Logcat"
        if (action in pendingFeatureNames) return
        if (enabled && action in activeFeatureNames) return
        if (!enabled) {
            activeFeatureNames = activeFeatureNames - action
            Toast.makeText(this, "Limpador de Logcat desativado", Toast.LENGTH_SHORT).show()
            return
        }
        if (!shizukuBinderReady || !shizukuGrantedState) {
            Toast.makeText(this, "Conecte e autorize o Shizuku antes de limpar o Logcat", Toast.LENGTH_LONG).show()
            requestShizukuPermissionIfAvailable()
            return
        }
        pendingFeatureNames = pendingFeatureNames + action
        commandError = ""
        executePrivileged("logcat -c && echo GHOSTPANEL_LOGCAT_OK") { result ->
            pendingFeatureNames = pendingFeatureNames - action
            if (result?.contains("GHOSTPANEL_LOGCAT_OK") == true) {
                activeFeatureNames = activeFeatureNames + action
                commandError = ""
                Toast.makeText(this, "Buffers do Logcat limpos com sucesso", Toast.LENGTH_SHORT).show()
            } else {
                commandError = result?.trim()?.takeIf { it.isNotEmpty() } ?: "Shizuku não confirmou a limpeza do Logcat"
                Toast.makeText(this, "Falha ao limpar o Logcat: $commandError", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun setFeatureEnabled(action: String, enabled: Boolean) {
        if (action == "Limpador de Logcat") {
            setLogcatCleanerEnabled(enabled)
            return
        }
        if (action in pendingFeatureNames) return
        if (enabled && action in activeFeatureNames) return
        if (!enabled) {
            if (!shizukuBinderReady || !shizukuGrantedState) {
                Toast.makeText(this, "Conecte e autorize o Shizuku para remover o arquivo", Toast.LENGTH_LONG).show()
                requestShizukuPermissionIfAvailable()
                return
            }
            pendingFeatureNames = pendingFeatureNames + action
            commandError = ""
            val targetFile = File(resolveTargetDir(), featureFileName(action))
            val path = shellQuote(targetFile.absolutePath)
            executePrivileged("rm -f $path && test ! -e $path && echo GHOSTPANEL_DELETE_OK") { result ->
                pendingFeatureNames = pendingFeatureNames - action
                if (result?.contains("GHOSTPANEL_DELETE_OK") == true) {
                    activeFeatureNames = activeFeatureNames - action
                    commandError = ""
                    clearTemporaryDirectory(File(Environment.getExternalStorageDirectory(), ".teste"))
                    Toast.makeText(this, "$action desativado • JSON removido", Toast.LENGTH_SHORT).show()
                } else {
                    commandError = result?.trim()?.takeIf { it.isNotEmpty() } ?: "Shizuku não confirmou a remoção do JSON"
                    Toast.makeText(this, "Não foi possível desativar $action: $commandError", Toast.LENGTH_LONG).show()
                    Log.e("GhostPanel", "Falha removendo JSON de $action: $commandError")
                }
            }
            return
        }
        if (!shizukuBinderReady || !shizukuGrantedState) {
            Toast.makeText(this, "Conecte e autorize o Shizuku antes de ativar opções", Toast.LENGTH_LONG).show()
            requestShizukuPermissionIfAvailable()
            return
        }
        if (!hasAllFilesAccess()) {
            requestAllFilesAccess()
            Toast.makeText(this, "Ative a permissão de todos os arquivos", Toast.LENGTH_SHORT).show()
            return
        }

        pendingFeatureNames = pendingFeatureNames + action
        commandError = ""
        val name = featureFileName(action)
        val injectedFile = File(resolveTargetDir(), name)
        val stagingDir = File(Environment.getExternalStorageDirectory(), ".teste")
        val stagingFile = File(stagingDir, name)

        clearTemporaryDirectory(stagingDir)
        if (!stagingDir.mkdirs() && !stagingDir.isDirectory) {
            pendingFeatureNames = pendingFeatureNames - action
            commandError = "Falha ao criar a pasta temporária .teste"
            Toast.makeText(this, commandError, Toast.LENGTH_LONG).show()
            return
        }

        val createdAt = System.currentTimeMillis()
        val featureId = name.removePrefix("ghostpanel_").removeSuffix(".json")
        val displaySettings = JSONObject()
            .put("theme", "ghost-lateral")
            .put("accent", "#25C272")
            .put("animations", true)
        val moduleMap = JSONObject()
            .put("profile_loader", "core/profile/loader")
            .put("feature_dispatch", "bridge/shizuku/dispatch")
            .put("file_writer", "storage/profile/write")
            .put("file_cleanup", "storage/profile/remove")
        val apiOperations = JSONObject()
            .put("namespace", "api/ghostpanel/v1")
            .put("activate", "features/$featureId/inject")
            .put("deactivate", "features/$featureId/remove")
            .put("scope", "local-reference")
        val jsonContent = JSONObject()
            .put("schema", JSONObject()
                .put("id", "com.ghostpanel.feature-profile")
                .put("version", "2.0")
                .put("revision", 1))
            .put("profile", JSONObject()
                .put("id", "gp.profile.$featureId")
                .put("name", action)
                .put("type", "feature")
                .put("state", "enabled")
                .put("enabled", true))
            .put("target", JSONObject()
                .put("game_name", game)
                .put("package_name", targetPkg)
                .put("directory", "Android/data/$targetPkg/files"))
            .put("api", apiOperations)
            .put("modules", moduleMap)
            .put("settings", JSONObject()
                .put("feature", JSONObject()
                    .put("id", featureId)
                    .put("enabled", true))
                .put("display", JSONObject()
                    .put("theme_id", "ghost-lateral")
                    .put("accent_color", "#25C272")
                    .put("animations_enabled", true)))
            .put("metadata", JSONObject()
                .put("generator", "GhostPanel")
                .put("generator_version", BuildConfig.VERSION_NAME)
                .put("profile_format", "gp-profile/2")
                .put("created_at_utc", Instant.ofEpochMilli(createdAt).toString())
                .put("created_at_epoch_ms", createdAt))
            .put("schema_version", 1)
            // Keep the original fields for compatibility with existing readers.
            .put("title", action)
            .put("game", game)
            .put("package", targetPkg)
            .put("shizuku_granted", shizukuGrantedState)
            .put("created_at", createdAt)
            .put("display", displaySettings)
            .toString(2)
        try {
            stagingFile.writeText(jsonContent, Charsets.UTF_8)
        } catch (error: Exception) {
            clearTemporaryDirectory(stagingDir)
            pendingFeatureNames = pendingFeatureNames - action
            commandError = "Falha ao preparar JSON: ${error.message ?: "erro de arquivo"}"
            Toast.makeText(this, commandError, Toast.LENGTH_LONG).show()
            return
        }

        val destinationParent = injectedFile.parentFile?.absolutePath
        if (destinationParent == null) {
            clearTemporaryDirectory(stagingDir)
            pendingFeatureNames = pendingFeatureNames - action
            commandError = "Destino inválido para o arquivo"
            Toast.makeText(this, commandError, Toast.LENGTH_LONG).show()
            return
        }
        val command = "mkdir -p ${shellQuote(destinationParent)} && cp -f ${shellQuote(stagingFile.absolutePath)} ${shellQuote(injectedFile.absolutePath)} && test -s ${shellQuote(injectedFile.absolutePath)} && echo GHOSTPANEL_COPY_OK"
        executePrivileged(command) { result ->
            clearTemporaryDirectory(stagingDir)
            pendingFeatureNames = pendingFeatureNames - action
            if (result?.contains("GHOSTPANEL_COPY_OK") == true) {
                activeFeatureNames = activeFeatureNames + action
                commandError = ""
                Toast.makeText(this, "$action ativado • arquivo copiado", Toast.LENGTH_SHORT).show()
            } else {
                commandError = result?.trim()?.takeIf { it.isNotEmpty() } ?: "Shizuku não confirmou a cópia"
                Toast.makeText(this, "Cópia Shizuku falhou: $commandError", Toast.LENGTH_LONG).show()
                Log.e("GhostPanel", "Falha na cópia para $action: $commandError")
            }
        }
    }

}

@Composable
private fun GameTile(badge: String, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = RowBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, BorderSoft),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BadgeBg),
                contentAlignment = Alignment.Center
            ) {
                Text(badge, color = EmeraldAccent, fontWeight = FontWeight.Black, fontSize = 12.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = TextMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(subtitle, color = TextDim, fontSize = 11.sp)
            }
            Icon(Icons.Outlined.KeyboardArrowRight, contentDescription = null, tint = EmeraldAccent)
        }
    }
}

private data class SidebarTab(
    val id: String,
    val label: String,
    val badge: String?,
    val icon: ImageVector
)

@Composable
private fun CompactFloatingPanel(
    gameLabel: String,
    shizukuActive: Boolean,
    onMin: () -> Unit,
    onClose: () -> Unit,
    activeFeatures: Set<String>,
    pendingFeatures: Set<String>,
    onFeatureToggle: (String, Boolean) -> Unit,
    serviceError: String,
    invisible: Boolean,
    onInvisible: (Boolean) -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    var selectedTab by remember { mutableStateOf("Legit") }
    val tabs = listOf("Legit", "Otimização", "Config")

    Column(
        modifier = Modifier
            .width(320.dp)
            .heightIn(min = 320.dp, max = 430.dp)
            .shadow(18.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF151D19), PanelBg)))
            .border(1.dp, BorderSoft, RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        onDrag(drag.x, drag.y)
                    }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(BadgeBg)
                    .border(1.dp, EmeraldAccent.copy(alpha = 0.45f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("G", color = EmeraldAccent, fontSize = 18.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("GHOST PANEL", color = TextMain, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                Text(gameLabel, color = TextDim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Surface(
                color = if (shizukuActive) BadgeBg else RowBg,
                shape = CircleShape,
                border = BorderStroke(1.dp, if (shizukuActive) EmeraldAccent.copy(alpha = 0.45f) else BorderSoft)
            ) {
                Text(
                    if (shizukuActive) "SHIZUKU ON" else "SHIZUKU OFF",
                    color = if (shizukuActive) EmeraldAccent else TextDim,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)
                )
            }
            Text(
                "−",
                color = TextDim,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onMin() }.padding(horizontal = 7.dp, vertical = 4.dp)
            )
            Text(
                "×",
                color = TextDim,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onClose() }.padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            tabs.forEach { tab ->
                Surface(
                    onClick = { selectedTab = tab },
                    color = if (selectedTab == tab) RowSelectedBg else RowBg,
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, if (selectedTab == tab) EmeraldAccent.copy(alpha = 0.5f) else BorderSoft)
                ) {
                    Text(
                        tab,
                        color = if (selectedTab == tab) EmeraldAccent else TextDim,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = BorderSoft)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            when (selectedTab) {
                "Legit" -> listOf(
                    "Auxílio" to "Perfil JSON no destino do jogo",
                    "Precision" to "Parâmetros de precisão",
                    "Hs Legit" to "Configuração auxiliar",
                    "Códigos JSON" to "Pacote JSON padrão"
                ).forEach { (title, subtitle) ->
                    LateralSwitchRow(
                        title = title,
                        tag = "JSON",
                        subtitle = if (title in pendingFeatures) "Executando comando…" else subtitle,
                        checked = title in activeFeatures,
                        pending = title in pendingFeatures,
                        onCheckedChange = { onFeatureToggle(title, it) }
                    )
                }

                "Otimização" -> {
                    LateralSwitchRow(
                        title = "Otimização JSON",
                        tag = "JSON",
                        subtitle = if ("Otimização JSON" in pendingFeatures) "Executando comando…" else "Perfil de desempenho no destino",
                        checked = "Otimização JSON" in activeFeatures,
                        pending = "Otimização JSON" in pendingFeatures,
                        onCheckedChange = { onFeatureToggle("Otimização JSON", it) }
                    )
                    LateralSwitchRow(
                        title = "Reduzir lag",
                        tag = "PERF",
                        subtitle = if ("Reduzir lag" in pendingFeatures) "Copiando arquivo…" else "Perfil JSON no destino do jogo",
                        checked = "Reduzir lag" in activeFeatures,
                        pending = "Reduzir lag" in pendingFeatures,
                        onCheckedChange = { onFeatureToggle("Reduzir lag", it) }
                    )
                    LateralSwitchRow(
                        title = "Anti Lag VTT",
                        tag = "SAFE",
                        subtitle = if ("Anti Lag VTT" in pendingFeatures) "Copiando arquivo…" else "Perfil JSON no destino do jogo",
                        checked = "Anti Lag VTT" in activeFeatures,
                        pending = "Anti Lag VTT" in pendingFeatures,
                        onCheckedChange = { onFeatureToggle("Anti Lag VTT", it) }
                    )
                }

                else -> {
                    LateralSwitchRow(
                        title = "Limpador de Logcat",
                        tag = "SYS",
                        subtitle = if ("Limpador de Logcat" in pendingFeatures) "Limpando buffers…" else "Limpa os buffers do Logcat ao ativar",
                        checked = "Limpador de Logcat" in activeFeatures,
                        pending = "Limpador de Logcat" in pendingFeatures,
                        onCheckedChange = { onFeatureToggle("Limpador de Logcat", it) }
                    )
                    LateralSwitchRow(
                        title = "Flutuante invisível",
                        tag = "UI",
                        subtitle = "Oculta a bolha sem mover sua posição",
                        checked = invisible,
                        onCheckedChange = onInvisible
                    )
                    if (serviceError.isNotBlank()) {
                        Text(
                            "Shizuku: $serviceError",
                            color = Color(0xFFFFB74D),
                            fontSize = 9.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(if (shizukuActive) EmeraldAccent else TextDim))
            Spacer(Modifier.width(6.dp))
            Text(
                if (shizukuActive) "Toque no switch para ligar/desligar" else "Conecte o Shizuku para aplicar opções",
                color = TextDim,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LateralOverlayPanel(
    gameLabel: String,
    shizukuActive: Boolean,
    onMin: () -> Unit,
    onClose: () -> Unit,
    onJson: (String) -> Unit,
    invisible: Boolean,
    onInvisible: (Boolean) -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    var selectedTab by remember { mutableStateOf("Legit") }
    var hiddenState by remember { mutableStateOf(invisible) }

    val tabs = listOf(
        SidebarTab("Legit", "Legit", "4", Icons.Outlined.Home),
        SidebarTab("Otimização", "Otimização", "3", Icons.Outlined.Speed),
        SidebarTab("Config", "Config", "2", Icons.Outlined.Settings)
    )

    Row(
        modifier = Modifier
            .width(460.dp)
            .height(268.dp)
            .shadow(20.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(PanelBg)
            .border(1.dp, BorderSoft, RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    onDrag(drag.x, drag.y)
                }
            }
    ) {
        Column(
            modifier = Modifier
                .width(138.dp)
                .fillMaxHeight()
                .background(SidebarBg)
                .border(1.dp, BorderSoft, RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp))
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(BadgeBg)
                            .border(1.dp, EmeraldAccent.copy(alpha = 0.45f), RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("G", color = EmeraldAccent, fontWeight = FontWeight.Black, fontSize = 11.sp)
                    }
                    Spacer(Modifier.width(7.dp))
                    Column {
                        Text("GHOST PANEL", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 10.sp, maxLines = 1)
                        Text(gameLabel, color = TextDim, fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(Modifier.height(10.dp))

                tabs.forEach { tab ->
                    val isSelected = selectedTab == tab.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .background(if (isSelected) RowSelectedBg else Color.Transparent)
                            .clickable { selectedTab = tab.id }
                            .padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(if (isSelected) EmeraldAccent else Color.Transparent)
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            tint = if (isSelected) EmeraldAccent else TextDim,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = tab.label,
                            color = if (isSelected) TextMain else TextDim,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (tab.badge != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isSelected) BadgeBg else Color(0xFF1A211D))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = tab.badge,
                                    color = if (isSelected) EmeraldAccent else TextDim,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                HorizontalDivider(color = BorderSoft)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(EmeraldAccent)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (shizukuActive) "Shizuku: OK" else "Status: Ativo",
                        color = EmeraldAccent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text("Rota /.teste • 20s", color = TextDim, fontSize = 8.sp)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .height(13.dp)
                            .background(EmeraldAccent)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = selectedTab,
                        color = TextMain,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = RowBg,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, BorderSoft)
                    ) {
                        Text(
                            if (shizukuActive) "SHIZUKU" else "JSON • 20s",
                            color = EmeraldAccent,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        "—",
                        color = TextDim,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onMin() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    Text(
                        "×",
                        color = TextDim,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onClose() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when (selectedTab) {
                    "Legit" -> {
                        LateralActionRow(
                            title = "Auxílio",
                            tag = "JSON",
                            subtitle = "Injeta perfil via /.teste no destino escolhido",
                            icon = Icons.Outlined.Bolt
                        ) { onJson("Auxílio") }

                        LateralActionRow(
                            title = "Precision",
                            tag = "JSON",
                            subtitle = "Aplica parâmetros de mira e limpeza em 20s",
                            icon = Icons.Outlined.Shield
                        ) { onJson("Precision") }

                        LateralActionRow(
                            title = "Hs Legit",
                            tag = "JSON",
                            subtitle = "Gera e copia configuração para pasta do jogo",
                            icon = Icons.Outlined.Bolt
                        ) { onJson("Hs Legit") }

                        LateralActionRow(
                            title = "Códigos JSON",
                            tag = "JSON",
                            subtitle = "Dispara pacote JSON padrão com auto-remoção",
                            icon = Icons.Outlined.Build
                        ) { onJson("Códigos JSON") }
                    }

                    "Otimização" -> {
                        LateralActionRow(
                            title = "Otimização JSON",
                            tag = "JSON",
                            subtitle = "Copia perfil de desempenho via /.teste",
                            icon = Icons.Outlined.Bolt
                        ) { onJson("Otimização JSON") }

                        LateralActionRow(
                            title = "Reduzir lag",
                            tag = "JSON",
                            subtitle = "Copia o arquivo de perfil para o destino do jogo",
                            icon = Icons.Outlined.Speed
                        ) { onJson("Reduzir lag") }

                        LateralActionRow(
                            title = "Anti Lag VTT",
                            tag = "JSON",
                            subtitle = "Copia o arquivo de perfil para o destino do jogo",
                            icon = Icons.Outlined.Shield
                        ) { onJson("Anti Lag VTT") }
                    }

                    else -> {
                        LateralActionRow(
                            title = "Limpador de Logcat",
                            tag = "SYS",
                            subtitle = "Limpa os buffers do Logcat quando acionado",
                            icon = Icons.Outlined.Bolt
                        ) { onJson("Limpador de Logcat") }

                        LateralSwitchRow(
                            title = "Flutuante invisível",
                            tag = "UI",
                            subtitle = "Oculta visualmente a bolha minimizada",
                            checked = hiddenState,
                            onCheckedChange = {
                                hiddenState = it
                                onInvisible(it)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LateralActionRow(
    title: String,
    tag: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = RowBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, BorderSoft),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = EmeraldAccent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        color = TextMain,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(BadgeBg)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(tag, color = EmeraldAccent, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    text = subtitle,
                    color = TextDim,
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = "INJETAR",
                color = EmeraldAccent,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun LateralSwitchRow(
    title: String,
    tag: String,
    subtitle: String,
    checked: Boolean,
    pending: Boolean = false,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        color = RowBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, BorderSoft),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        color = TextMain,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF1F2723))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(tag, color = TextDim, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    text = subtitle,
                    color = TextDim,
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = checked,
                enabled = !pending,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = EmeraldAccent,
                    uncheckedThumbColor = TextDim,
                    uncheckedTrackColor = Color(0xFF232B27)
                )
            )
        }
    }
}

@Composable
private fun MiniBubble(invisible: Boolean, onTap: () -> Unit, onDrag: (Float, Float) -> Unit) {
    val visualStyle = if (invisible) {
        Modifier
    } else {
        Modifier
            .shadow(10.dp, CircleShape)
            .background(BadgeBg, CircleShape)
            .border(1.5.dp, EmeraldAccent, CircleShape)
    }
    Box(
        modifier = Modifier
            .size(52.dp)
            .then(visualStyle)
            .clip(CircleShape)
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    onDrag(drag.x, drag.y)
                }
            }
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) },
        contentAlignment = Alignment.Center
    ) {
        if (!invisible) Text("G", color = EmeraldAccent, fontWeight = FontWeight.Black, fontSize = 18.sp)
    }
}
