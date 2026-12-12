package com.bo.injector

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.unit.sp
import com.bo.injector.core.Injector
import com.bo.injector.core.Signer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.KeyFactory
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec

private val Bg = Color(0xFF0B1220)
private val Card = Color(0xFF131C2B)
private val CardSoft = Color(0xFF0E1626)
private val Accent = Color(0xFF3B82F6)
private val TextMain = Color(0xFFE8F1FF)
private val TextDim = Color(0xFF8FA6BF)
private val Stroke = Color(0x1FFFFFFF)
private val Danger = Color(0xFFFF6B6B)
private val Ok = Color(0xFF4ADE80)

private val scheme = darkColorScheme(
    primary = Accent,
    background = Bg,
    surface = Card,
    onPrimary = Color.White,
    onBackground = TextMain,
    onSurface = TextMain,
)

private val presets = listOf(
    "#3B82F6" to Color(0xFF3B82F6),
    "#10B981" to Color(0xFF10B981),
    "#F59E0B" to Color(0xFFF59E0B),
    "#EC4899" to Color(0xFFEC4899),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = scheme) {
                Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
                    Box(Modifier.windowInsetsPadding(WindowInsets.systemBars)) {
                        Screen()
                    }
                }
            }
        }
    }
}

@Composable
private fun Screen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("选择一个 APK 开始") }
    var picked by remember { mutableStateOf<File?>(null) }
    var pickedName by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<Injector.Info?>(null) }
    var outApk by remember { mutableStateOf<File?>(null) }
    var savedName by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    var colorIdx by remember { mutableStateOf(0) }
    var mode by remember { mutableStateOf(0) } // 0=系统悬浮 1=仅应用内
    var hookNet by remember { mutableStateOf(false) }
    var hookTime by remember { mutableStateOf(false) }
    var defaultSpeed by remember { mutableStateOf(1f) }
    var ballIdx by remember { mutableStateOf(0) }   // 0=默认 1/2/3=预设 4=自选
    var customBall by remember { mutableStateOf<ByteArray?>(null) }
    var bgIdx by remember { mutableStateOf(0) }     // 0=默认无背景 1=自选图片
    var customBg by remember { mutableStateOf<ByteArray?>(null) }
    var previewing by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var previewLight by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf<PreviewOverlay?>(null) }

    fun analyze(uri: Uri) {
        scope.launch {
            busy = true
            error = null
            outApk = null
            info = null
            status = "读取文件…"
            try {
                val f = withContext(Dispatchers.IO) { copyToCache(ctx, uri) }
                picked = f
                pickedName = queryName(ctx, uri) ?: f.name
                status = "解析清单…"
                val i = withContext(Dispatchers.IO) { Injector.analyze(f) }
                info = i
                status = "就绪，可以注入"
            } catch (t: Throwable) {
                status = "解析失败"
                error = t.message ?: t.toString()
            } finally {
                busy = false
            }
        }
    }

    fun generate() {
        val src = picked ?: return
        val i = info ?: return
        scope.launch {
            busy = true
            error = null
            outApk = null
            try {
                status = "注入清单与 payload…"
                val outDir = File(ctx.cacheDir, "build").apply { mkdirs() }
                val unsigned = File(outDir, "unsigned.apk")
                val baseName = "${i.pkg}-injected.apk"
                val signed = File(outDir, baseName)
                val payload = withContext(Dispatchers.IO) { readAsset(ctx, "payload.dex") }
                val nativeLib = withContext(Dispatchers.IO) { readAsset(ctx, "libbomem.so") }
                val nativeLib32 = withContext(Dispatchers.IO) { readAsset(ctx, "libbomem-v7.so") }
                val icons = withContext(Dispatchers.IO) {
                    val map = mutableMapOf(
                        "assets/bo_icon_mem.png" to readAsset(ctx, "icon_mem.png"),
                        "assets/bo_icon_img.png" to readAsset(ctx, "icon_img.png"),
                        "assets/bo_icon_net.png" to readAsset(ctx, "icon_net.png"),
                        "assets/bo_icon_file.png" to readAsset(ctx, "icon_file.png"),
                        "assets/bo_icon_speed.png" to readAsset(ctx, "icon_speed.png"),
                    )
                    val ball: ByteArray? = when (ballIdx) {
                        1 -> readAsset(ctx, "ball_blue.png")
                        2 -> readAsset(ctx, "ball_green.png")
                        3 -> readAsset(ctx, "ball_pink.png")
                        4 -> customBall
                        else -> null
                    }
                    if (ball != null && ball.isNotEmpty()) map["assets/bo_ball.png"] = ball
                    if (bgIdx == 1 && customBg != null && customBg!!.isNotEmpty()) {
                        map["assets/bo_bg.png"] = customBg!!
                    }
                    map
                }
                val cfg = JSONObject().apply {
                    put("color", presets[colorIdx].first)
                    put("mode", if (mode == 0) "system" else "app")
                    put("net", if (hookNet) "1" else "0")
                    put("time", if (hookTime) "1" else "0")
                    put("speed", defaultSpeed.toDouble())
                    put("size", 56)
                    put("x", 16)
                    put("y", 220)
                }.toString().toByteArray(Charsets.UTF_8)

                var saved: String? = null
                withContext(Dispatchers.IO) {
                    Injector.inject(src, unsigned, Injector.newAuthority(i.pkg ?: "app"), payload, cfg, nativeLib, nativeLib32, icons, hookNet, hookTime)
                    val key = loadKey(ctx)
                    val cert = loadCert(ctx)
                    Signer.sign(unsigned, signed, key, cert, i.minSdk)
                    unsigned.delete()
                    saved = exportToDownloads(ctx, signed, baseName)
                }
                savedName = saved
                outApk = signed
                status = "已生成并签名（v1/v2/v3）"
            } catch (t: Throwable) {
                status = "注入失败"
                error = t.message ?: t.toString()
            } finally {
                busy = false
            }
        }
    }

    val ballPick = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    } catch (t: Throwable) {
                        null
                    }
                }
                if (bytes != null) {
                    customBall = bytes
                    ballIdx = 4
                } else {
                    error = "读取图片失败"
                }
            }
        }
    }

    val bgPick = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    } catch (t: Throwable) {
                        null
                    }
                }
                if (bytes != null) {
                    customBg = bytes
                    bgIdx = 1
                } else {
                    error = "读取背景图失败"
                }
            }
        }
    }

    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) analyze(uri) }

    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("浮窗工坊", color = TextMain, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            Text(
                "?",
                color = Accent,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(CardSoft)
                    .clickable { showHelp = true }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "FloatCraft · 选 APK，静态注入悬浮窗",
            color = TextDim, fontSize = 13.sp
        )
        Spacer(Modifier.height(18.dp))

        CardBox {
            Text("1 · 选择目标 APK", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { picker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "application/zip")) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent),
            ) {
                Text(if (pickedName == null) "选择 APK 文件" else "重新选择", fontSize = 15.sp)
            }
            if (pickedName != null) {
                Spacer(Modifier.height(8.dp))
                Text(pickedName ?: "", color = TextDim, fontSize = 12.sp)
            }
        }

        if (info != null) {
            Spacer(Modifier.height(14.dp))
            val i = info!!
            CardBox {
                Text("2 · 目标信息", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                MetaRow("包名", i.pkg ?: "?")
                MetaRow("版本", "${i.versionName ?: "?"} (${i.versionCode ?: "?"})")
                MetaRow("minSdk", i.minSdk.toString())
                MetaRow("dex 数", i.dexCount.toString())
                MetaRow("ABI", i.abi ?: "?")
                MetaRow("体积", "%.1f MB".format(i.size / 1048576.0))
                MetaRow(
                    "悬浮窗权限",
                    if (i.hasOverlay) "已声明，跳过" else "未声明，将添加",
                    if (i.hasOverlay) TextDim else Ok
                )
                if (i.packer != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "⚠ 疑似加固/壳：${i.packer}，注入后可能闪退",
                        color = Danger, fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            CardBox {
                Text("3 · 悬浮窗外观", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("悬浮球颜色", color = TextDim, fontSize = 12.sp)
                    Spacer(Modifier.width(12.dp))
                    presets.forEachIndexed { idx, p ->
                        ColorDot(p.second, idx == colorIdx) { colorIdx = idx }
                        Spacer(Modifier.width(10.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("显示范围", color = TextDim, fontSize = 12.sp)
                    Spacer(Modifier.width(12.dp))
                    ModeChip("系统悬浮", mode == 0) { mode = 0 }
                    Spacer(Modifier.width(8.dp))
                    ModeChip("仅应用内", mode == 1) { mode = 1 }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (mode == 0) "一直显示在桌面和其他应用之上"
                    else "只在目标应用前台时显示，切到桌面/其他应用自动隐藏",
                    color = TextDim, fontSize = 11.sp
                )
                Spacer(Modifier.height(10.dp))
                Text("悬浮球图标", color = TextDim, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ModeChip("默认", ballIdx == 0) { ballIdx = 0; customBall = null }
                    Spacer(Modifier.width(8.dp))
                    ModeChip("蓝", ballIdx == 1) { ballIdx = 1; customBall = null }
                    Spacer(Modifier.width(8.dp))
                    ModeChip("绿", ballIdx == 2) { ballIdx = 2; customBall = null }
                    Spacer(Modifier.width(8.dp))
                    ModeChip("粉", ballIdx == 3) { ballIdx = 3; customBall = null }
                    Spacer(Modifier.width(8.dp))
                    ModeChip("选图", ballIdx == 4) { ballPick.launch("image/*") }
                }
                Text(
                    if (ballIdx == 0) "不选就用默认的（代码画的渐变球）"
                    else if (ballIdx == 4) "使用你选的图片（建议正方形 PNG）"
                    else "使用内置预设图标",
                    color = TextDim, fontSize = 11.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("悬浮窗背景图", color = TextDim, fontSize = 12.sp)
                    Spacer(Modifier.width(10.dp))
                    ModeChip("默认纯色", bgIdx == 0) { bgIdx = 0; customBg = null }
                    Spacer(Modifier.width(8.dp))
                    ModeChip("选图", bgIdx == 1) { bgPick.launch("image/*") }
                }
                Text(
                    if (bgIdx == 1 && customBg != null) "所有悬浮窗都会用这张图（居中裁剪 + 半透明 + 圆角）"
                    else "不选就用纯色背景",
                    color = TextDim, fontSize = 11.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(
                        checked = hookNet,
                        onCheckedChange = { hookNet = it },
                    )
                    Text("注入网络监听", color = TextMain, fontSize = 13.sp)
                }
                Text(
                    if (hookNet) "会改写目标 dex（钩 OkHttp），有完整性校验的包可能因此闪退"
                    else "关闭：不改 dex，最稳；需要抓请求时再打开",
                    color = TextDim, fontSize = 11.sp
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(
                        checked = hookTime,
                        onCheckedChange = { hookTime = it },
                    )
                    Text("注入时间变速（测试）", color = TextMain, fontSize = 13.sp)
                }
                Text(
                    if (hookTime) "改写 Handler.postDelayed 调用；注入后可在「变速（测试）」工具里无极调节倍率"
                    else "关闭：时间函数保持原样",
                    color = TextDim, fontSize = 11.sp
                )
                if (hookTime) {
                    Text("默认倍率：${String.format("%.2f", defaultSpeed)}x", color = TextDim, fontSize = 12.sp)
                    androidx.compose.material3.Slider(
                        value = defaultSpeed,
                        onValueChange = { defaultSpeed = it },
                        valueRange = 0.25f..8f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    overlay?.hide()
                    if (!android.provider.Settings.canDrawOverlays(ctx)) {
                        try {
                            ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (t: Throwable) {
                        }
                        error = "先给「浮窗工坊」开启「显示在其他应用上层」，再点一次预览"
                    } else {
                        error = null
                        val ballBytes = when (ballIdx) {
                            1 -> assetBytes(ctx, "ball_blue.png")
                            2 -> assetBytes(ctx, "ball_green.png")
                            3 -> assetBytes(ctx, "ball_pink.png")
                            4 -> customBall
                            else -> null
                        }
                        val o = PreviewOverlay(ctx, ballBytes, customBg, 56, 100)
                        o.show()
                        overlay = o
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CardSoft),
            ) { Text("预览悬浮窗效果", fontSize = 14.sp, color = TextMain) }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { generate() },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (busy) Color(0xFF2A3A52) else Accent),
            ) {
                Text(if (busy) "处理中…" else "注入并签名", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), color = Accent, strokeWidth = 1.5.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(status, color = if (error != null) Danger else TextDim, fontSize = 12.sp)
        }
        if (error != null) {
            Spacer(Modifier.height(6.dp))
            Text(error ?: "", color = Danger, fontSize = 12.sp)
        }

        if (outApk != null) {
            Spacer(Modifier.height(14.dp))
            val f = outApk!!
            CardBox {
                Text("4 · 完成", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${f.name} · %.1f MB".format(f.length() / 1048576.0),
                    color = TextDim, fontSize = 12.sp
                )
                if (savedName != null) {
                    Spacer(Modifier.height(4.dp))
                    Text("已保存到 ${savedName}", color = Ok, fontSize = 12.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text(Injector.lastHookInfo, color = TextDim, fontSize = 11.sp)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { installApk(ctx, f) },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent),
                ) { Text("安装到手机") }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { openOverlaySettings(ctx, info?.pkg) },
                        modifier = Modifier.weight(1f),
                    ) { Text("开启悬浮窗权限", color = TextDim, fontSize = 13.sp) }
                    TextButton(
                        onClick = { launchApp(ctx, info?.pkg) },
                        modifier = Modifier.weight(1f),
                    ) { Text("启动目标应用", color = TextDim, fontSize = 13.sp) }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "装好后请在系统中允许「显示在其他应用上层」，再打开目标应用即可看到悬浮球。",
                    color = TextDim, fontSize = 11.sp
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = Stroke)
        Spacer(Modifier.height(10.dp))
        Text(
            "仅用于你拥有或已获授权修改的应用；重签名会改变签名，含校验的 App 可能无法运行。",
            color = TextDim, fontSize = 11.sp
        )
        Spacer(Modifier.height(24.dp))
    }

    if (showHelp) {
        HelpSheet(onClose = { showHelp = false })
    }

    if (previewing) {
        val ballBytes = when (ballIdx) {
            1 -> assetBytes(ctx, "ball_blue.png")
            2 -> assetBytes(ctx, "ball_green.png")
            3 -> assetBytes(ctx, "ball_pink.png")
            4 -> customBall
            else -> null
        }
        PreviewLayer(
            sizeDp = 56,
            alphaPct = 100,
            ball = bytesBitmap(ballBytes),
            bg = bytesBitmap(customBg),
            icons = listOf(
                assetBitmap(ctx, "icon_mem.png"),
                assetBitmap(ctx, "icon_img.png"),
                assetBitmap(ctx, "icon_file.png"),
                assetBitmap(ctx, "icon_net.png"),
            ),
            light = previewLight,
            onToggleLight = { previewLight = !previewLight },
            onClose = { previewing = false },
        )
    }
    }
}

private fun assetBytes(ctx: android.content.Context, name: String): ByteArray? {
    return try {
        ctx.assets.open(name).use { it.readBytes() }
    } catch (t: Throwable) {
        null
    }
}

private fun bytesBitmap(bytes: ByteArray?): ImageBitmap? {
    if (bytes == null) return null
    return try {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (t: Throwable) {
        null
    }
}

private fun assetBitmap(ctx: android.content.Context, name: String): ImageBitmap? {
    return try {
        ctx.assets.open(name).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
    } catch (t: Throwable) {
        null
    }
}

@Composable
private fun PreviewLayer(
    sizeDp: Int,
    alphaPct: Int,
    ball: ImageBitmap?,
    bg: ImageBitmap?,
    icons: List<ImageBitmap?>,
    light: Boolean,
    onToggleLight: () -> Unit,
    onClose: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var pos by remember { mutableStateOf(Offset(24f, 200f)) }
    val cardBg = if (light) Color(0xFFF5F7FA) else Color(0xFF131C2B)
    val txt = if (light) Color(0xFF16202B) else Color(0xFFE8F1FF)
    val dim = if (light) Color(0xFF5B6B7B) else Color(0xFF8FA6BF)

    Box(Modifier.fillMaxSize().background(if (light) Color(0x33000000) else Color(0x66000000))) {
        Box(
            modifier = Modifier
                .offset { IntOffset(pos.x.toInt(), pos.y.toInt()) }
                .size(sizeDp.dp)
                .alpha(alphaPct / 100f)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .then(
                    if (ball == null) {
                        Modifier.background(
                            Brush.linearGradient(listOf(Color(0xFF3B82F6), Color(0xFF7C5CFF)))
                        )
                    } else Modifier
                )
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        pos = Offset(pos.x + drag.x, pos.y + drag.y)
                    }
                }
                .clickable { menuOpen = !menuOpen },
            contentAlignment = Alignment.Center,
        ) {
            if (ball != null) {
                Image(ball, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize())
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) {
                        Box(Modifier.size(4.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White))
                    }
                }
            }
        }

        if (menuOpen) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .width(300.dp)
                    .clip(RoundedCornerShape(18.dp))
            ) {
                if (bg != null) {
                    Image(bg, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().alpha(0.82f))
                    Box(Modifier.matchParentSize().background(Color(0x66000000)))
                } else {
                    Box(Modifier.matchParentSize().background(cardBg))
                }
                Column(Modifier.padding(14.dp)) {
                    Text("工具", color = dim, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    val names = listOf("内存工具", "图片查看器", "文件", "网络监听")
                    val descs = listOf("搜索 / 修改 / 冻结进程内存", "内存 + 界面上的图片",
                        "打开的文件 / 内存映射 / 应用目录", "查看请求网址、请求体与响应")
                    for (i in names.indices) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))) {
                                val ic = icons.getOrNull(i)
                                if (ic != null) {
                                    Image(ic, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                } else {
                                    Box(Modifier.fillMaxSize().background(Color(0xFF3B82F6)))
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(names[i], color = txt, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text(descs[i], color = dim, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        Row(
            Modifier.align(Alignment.BottomCenter).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeChip(if (light) "切回深色" else "切到亮色", false, onToggleLight)
            Spacer(Modifier.width(8.dp))
            ModeChip("关闭预览", false, onClose)
        }
    }
}

@Composable
private fun HelpSheet(onClose: () -> Unit) {
    val uri = LocalUriHandler.current
    Box(Modifier.fillMaxSize().background(Color(0xCC000000))) {
        Column(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.92f)
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Card)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("说明", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f))
                Text("关闭", color = TextDim, fontSize = 13.sp,
                    modifier = Modifier.clickable { onClose() }.padding(8.dp))
            }
            Spacer(Modifier.height(10.dp))

            HelpSection("怎么用")
            HelpLine("1. 选一个 APK（建议你拥有或已获授权的应用）")
            HelpLine("2. 按需配置：显示范围 / 悬浮球图标 / 背景图 / 网络监听")
            HelpLine("3. 点「注入并签名」，输出到 下载/BOInject")
            HelpLine("4. 安装后在系统里给目标应用开「显示在其他应用上层」，再打开它")

            Spacer(Modifier.height(12.dp))
            HelpSection("常见问题")
            HelpLine("· 注入后闪退：目标可能有签名/完整性校验或加固，勾选网络监听会改 dex，更容易触发")
            HelpLine("· 装了没球：先确认悬浮窗权限；系统悬浮模式在桌面可见，仅应用内模式只在目标前台显示")
            HelpLine("· 内存工具没结果：32 位/加固/加密值会搜不到；先用「自检」确认引擎可用")
            HelpLine("· 网络监听为空：只对 OkHttp 生效，且注入时必须勾选该选项")
            HelpLine("· 安装失败：签名不同需先卸载原版（数据会丢）")

            Spacer(Modifier.height(12.dp))
            HelpSection("实现原理")
            HelpLine("· 清单里加一个 ContentProvider，由系统在进程启动时创建，拉起悬浮窗")
            HelpLine("· 注入一个 payload dex（工具本体）+ 可选 native 库（内存读写）")
            HelpLine("· 可选 dex patch：给 OkHttpClient.Builder#build() 插一条 invoke，挂网络拦截器")
            HelpLine("· 用 apksig 重签名（v1+v2+v3），输出可安装包")

            Spacer(Modifier.height(12.dp))
            HelpSection("作者")
            HelpLine("相望x60")
            Text(
                "B站：https://b23.tv/Jn3QjjC",
                color = Accent,
                fontSize = 13.sp,
                modifier = Modifier
                    .clickable { uri.openUri("https://b23.tv/Jn3QjjC") }
                    .padding(vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun HelpSection(title: String) {
    Text(title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun HelpLine(text: String) {
    Text(text, color = TextDim, fontSize = 12.sp, lineHeight = 18.sp)
    Spacer(Modifier.height(2.dp))
}

@Composable
private fun CardBox(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = Card,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, Stroke, RoundedCornerShape(18.dp)),
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
private fun MetaRow(key: String, value: String, valueColor: Color = TextMain) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(key, color = TextDim, fontSize = 12.sp)
        Text(value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(if (selected) Color(0x333B82F6) else CardSoft, RoundedCornerShape(20.dp))
            .border(1.dp, if (selected) Accent else Stroke, RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(label, color = if (selected) TextMain else TextDim, fontSize = 12.sp)
    }
}

@Composable
private fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .background(color, CircleShape)
            .border(if (selected) 2.dp else 0.dp, Color.White, CircleShape)
            .clickable { onClick() }
    )
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Accent,
    unfocusedBorderColor = Stroke,
    focusedTextColor = TextMain,
    unfocusedTextColor = TextMain,
    focusedLabelColor = TextDim,
    unfocusedLabelColor = TextDim,
    cursorColor = Accent,
    focusedContainerColor = CardSoft,
    unfocusedContainerColor = CardSoft,
)

private fun exportToDownloads(ctx: Context, src: File, name: String): String? {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = ctx.contentResolver.insert(collection, values)
                ?: return null
            ctx.contentResolver.openOutputStream(uri)?.use { out ->
                src.inputStream().use { it.copyTo(out) }
            }
            ctx.contentResolver.update(uri, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null)
            "下载/$name"
        } else {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            src.copyTo(File(dir, name), overwrite = true)
            "下载/$name"
        }
    } catch (t: Throwable) {
        null
    }
}

private fun copyToCache(ctx: Context, uri: Uri): File {
    val f = File(ctx.cacheDir, "target-selected.apk")
    ctx.contentResolver.openInputStream(uri)?.use { input ->
        f.outputStream().use { out -> input.copyTo(out) }
    } ?: throw IllegalStateException("无法读取所选文件")
    return f
}

private fun queryName(ctx: Context, uri: Uri): String? {
    try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
    } catch (ignore: Throwable) {
    }
    return null
}

private fun readAsset(ctx: Context, name: String): ByteArray =
    ctx.assets.open(name).use { it.readBytes() }

private fun loadKey(ctx: Context): PrivateKey {
    val der = readAsset(ctx, "signer.pk8")
    return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(der))
}

private fun loadCert(ctx: Context): X509Certificate {
    val der = readAsset(ctx, "signer.crt.der")
    return CertificateFactory.getInstance("X.509")
        .generateCertificate(der.inputStream()) as X509Certificate
}

private fun installApk(ctx: Context, f: File) {
    val uri = ApkFileProvider.uriFor(f)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        clipData = ClipData.newRawUri("", uri)
    }
    ctx.startActivity(intent)
}

private fun openOverlaySettings(ctx: Context, pkg: String?) {
    val target = if (pkg.isNullOrEmpty()) {
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
    } else {
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkg"))
    }
    target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        ctx.startActivity(target)
    } catch (t: Throwable) {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun launchApp(ctx: Context, pkg: String?) {
    if (pkg.isNullOrEmpty()) return
    val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    ctx.startActivity(i)
}
