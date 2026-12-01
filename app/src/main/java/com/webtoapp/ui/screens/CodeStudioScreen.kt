package com.webtoapp.ui.screens

import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.webtoapp.core.golang.GoToolchainManager
import com.webtoapp.core.linux.HostProcessLauncher
import com.webtoapp.core.nodejs.NodeRuntime
import com.webtoapp.core.python.PythonDependencyManager
import com.webtoapp.ui.design.WtaScreen
import com.webtoapp.core.wordpress.WordPressDependencyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.concurrent.thread

private enum class StudioLanguage(val label: String, val extension: String, val sample: String) {
    PYTHON("Python", "py", "print(\"Hello from M1D Build\")\nfor number in range(1, 4):\n    print(number)"),
    JAVASCRIPT("JavaScript (Web)", "js", "console.log('Hello from M1D Build');\nconsole.log(2 + 3);"),
    NODE_JS("Node.js", "js", "console.log('Hello from Node.js');\nconsole.log(process.version);"),
    HTML("HTML", "html", "<!doctype html>\n<html>\n<head><meta charset=\"utf-8\"><title>M1D</title></head>\n<body><h1>Hello from M1D Build</h1></body>\n</html>"),
    CSS("CSS Preview", "css", "body {\n  font-family: sans-serif;\n  background: #0a1730;\n  color: white;\n  padding: 24px;\n}\nh1 { color: #39aaff; }"),
    PHP("PHP", "php", "<?php\necho \"Hello from M1D Build\\n\";\necho 2 + 3;\n"),
    GO("Go", "go", "package main\n\nimport \"fmt\"\n\nfunc main() {\n    fmt.Println(\"Hello from M1D Build\")\n}\n")
}

@Composable
fun CodeStudioScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val workspace = remember(context) { File(context.filesDir, "m1d_code_studio").apply { mkdirs() } }
    val nodeRuntime = remember(context) { NodeRuntime(context) }
    var language by remember { mutableStateOf(StudioLanguage.PYTHON) }
    var languageMenu by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf(StudioLanguage.PYTHON.sample) }
    var output by remember { mutableStateOf("جاهز. اختر اللغة ثم اكتب الكود واضغط تشغيل.") }
    var running by remember { mutableStateOf(false) }
    var currentProcess by remember { mutableStateOf<Process?>(null) }
    var showPackageDialog by remember { mutableStateOf(false) }
    var packageName by remember { mutableStateOf("") }
    var busyPackage by remember { mutableStateOf(false) }
    var webViewOutput by remember { mutableStateOf("") }
    var previewVersion by remember { mutableStateOf(0) }

    val preview = remember(context) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
            addJavascriptInterface(object {
                @JavascriptInterface
                fun log(message: String) {
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        webViewOutput = (webViewOutput + message + "\n").takeLast(12000)
                    }
                }
            }, "M1DConsole")
        }
    }
    DisposableEffect(preview) {
        onDispose {
            currentProcess?.destroy()
            nodeRuntime.stopServer()
            preview.stopLoading()
            preview.destroy()
        }
    }

    LaunchedEffect(language) {
        code = language.sample
        output = if (language in listOf(StudioLanguage.HTML, StudioLanguage.CSS, StudioLanguage.JAVASCRIPT, StudioLanguage.NODE_JS)) {
            "وضع المعاينة: HTML وCSS وJavaScript يعمل داخل WebView، وNode.js يعمل بمحركه المحلي عند توفره."
        } else {
            "${language.label}: سيتم التشغيل باستخدام محرك Android المدمج عند توفره."
        }
        previewVersion += 1
    }
    LaunchedEffect(language, previewVersion) {
        if (language in listOf(StudioLanguage.HTML, StudioLanguage.CSS, StudioLanguage.JAVASCRIPT)) {
            webViewOutput = ""
            val page = when (language) {
                StudioLanguage.HTML -> code
                StudioLanguage.CSS -> "<!doctype html><html><head><meta charset=\"utf-8\"><style>$code</style></head><body><h1>M1D Build</h1><p>CSS preview</p></body></html>"
                else -> """
                    <!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">
                    <style>body{font-family:monospace;background:#071329;color:#eaf3ff;padding:16px}pre{white-space:pre-wrap}</style></head>
                    <body><b>JavaScript output</b><pre id=\"log\"></pre>
                    <script>const out=document.getElementById('log');
                    ['log','info','warn','error'].forEach(k=>console[k]=(...a)=>{const s=a.map(x=>typeof x==='object'?JSON.stringify(x):String(x)).join(' ');out.textContent+=s+'\\n';M1DConsole.log(s);});
                    window.onerror=(m,s,l,c)=>{const t='Error: '+m+' ('+l+':'+c+')';out.textContent+=t+'\\n';M1DConsole.log(t);};</script>
                    <script>${code.replace("</script>", "<\\/script>")}</script></body></html>
                """.trimIndent()
            }
            preview.loadDataWithBaseURL("https://m1d.local/", page, "text/html", "UTF-8", null)
        }
    }

    WtaScreen(title = "M1D Code Studio", onBack = onBack) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GlassPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Code, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                        Column(Modifier.weight(1f)) {
                            Text("مساحة البرمجة", style = MaterialTheme.typography.titleLarge)
                            Text("اكتب، احفظ، شغّل، وتابع المخرجات في مكان واحد", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f), border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))) {
                            TextButton(onClick = { languageMenu = true }) { Text(language.label); Text("  ▾") }
                        }
                        DropdownMenu(expanded = languageMenu, onDismissRequest = { languageMenu = false }) {
                            StudioLanguage.values().forEach { item ->
                                DropdownMenuItem(text = { Text(item.label) }, onClick = { language = item; languageMenu = false })
                            }
                        }
                        Text(".${language.extension}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            GlassPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("محرر الأكواد", style = MaterialTheme.typography.titleMedium)
                        Text("M1D Editor", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 280.dp),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface, lineHeight = 19.sp),
                        minLines = 12,
                        maxLines = 35,
                        label = { Text("اكتب كودك هنا") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                        shape = RoundedCornerShape(18.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        GlassActionButton(
                            label = "تشغيل",
                            icon = { Icon(Icons.Rounded.PlayArrow, null) },
                            modifier = Modifier.weight(1f),
                            highlighted = true,
                            enabled = !running,
                            onClick = {
                                scope.launch {
                                    running = true
                                    output = "جارٍ التشغيل…"
                                    try {
                                        when (language) {
                                            StudioLanguage.HTML, StudioLanguage.CSS, StudioLanguage.JAVASCRIPT -> {
                                                previewVersion += 1
                                                output = "تم تحديث المعاينة المحلية بنجاح."
                                            }
                                            StudioLanguage.NODE_JS -> {
                                                val port = runNodeStudio(nodeRuntime, workspace, code)
                                                if (port > 0) {
                                                    preview.loadUrl("http://127.0.0.1:$port/")
                                                    output = "Node.js يعمل محليًا على 127.0.0.1:$port\nتظهر سجلات console في المعاينة."
                                                } else {
                                                    val state = nodeRuntime.serverState.value
                                                    output = (state as? NodeRuntime.ServerState.Error)?.message ?: "تعذر تشغيل Node.js. تحقق من تثبيت المحرك."
                                                }
                                            }
                                            else -> output = runStudioCode(context, workspace, language, code) { process -> currentProcess = process }
                                        }
                                    } catch (error: Exception) {
                                        output = "فشل التشغيل: ${error.message ?: error.javaClass.simpleName}"
                                    } finally {
                                        running = false
                                        currentProcess = null
                                    }
                                }
                            }
                        )
                        GlassActionButton(
                            label = "إيقاف",
                            icon = { Icon(Icons.Rounded.Stop, null) },
                            enabled = running,
                            onClick = { currentProcess?.destroy(); currentProcess = null; running = false; output += "\nتم طلب إيقاف العملية." }
                        )
                        GlassActionButton(
                            label = "حفظ",
                            icon = { Icon(Icons.Rounded.Save, null) },
                            onClick = {
                                val file = File(workspace, "main.${language.extension}")
                                file.parentFile?.mkdirs()
                                file.writeText(code)
                                output = "تم حفظ الملف: ${file.name}"
                            }
                        )
                    }
                    OutlinedButton(onClick = { showPackageDialog = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                        Icon(Icons.Rounded.Download, null)
                        Spacer(Modifier.size(8.dp))
                        Text("إدارة المكتبات والحزم")
                    }
                }
            }

            if (language in listOf(StudioLanguage.HTML, StudioLanguage.CSS, StudioLanguage.JAVASCRIPT, StudioLanguage.NODE_JS)) {
                GlassPanel(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("معاينة مباشرة", style = MaterialTheme.typography.titleMedium)
                        AndroidView(factory = { preview }, modifier = Modifier.fillMaxWidth().height(260.dp))
                        if (webViewOutput.isNotBlank()) Text(webViewOutput, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            GlassPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Terminal, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.size(8.dp))
                        Text("وحدة النتائج", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { output = ""; webViewOutput = "" }) { Icon(Icons.Rounded.DeleteSweep, null); Text("مسح") }
                    }
                    Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFF071329), border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f))) {
                        Text(output.ifBlank { "لا توجد مخرجات بعد." }, modifier = Modifier.fillMaxWidth().padding(14.dp), color = Color(0xFFDCEBFF), fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp)
                    }
                }
            }

            Text(
                "التشغيل يعتمد على توفر محرك اللغة وتوافق المكتبات مع Android. Java وKotlin وC/C++ وRust تحتاج مترجمات وأدوات إضافية غير مرفقة حاليًا.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showPackageDialog) {
        AlertDialog(
            onDismissRequest = { if (!busyPackage) showPackageDialog = false },
            title = { Text("إضافة مكتبة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(when (language) {
                        StudioLanguage.PYTHON -> "أدخل اسم حزمة PyPI مثل requests أو requests==2.32.3. ستضاف إلى بيئة هذا المشروع فقط."
                        StudioLanguage.GO -> "أدخل مسار وحدة Go مثل github.com/google/uuid. يلزم وجود Go toolchain واتصال إنترنت."
                        StudioLanguage.PHP -> "إدارة Composer غير مهيأة في مساحة العمل الحالية."
                        StudioLanguage.NODE_JS -> "محرك Node.js متاح للتشغيل، لكن npm غير مرفق في حزمة المحرك الحالية؛ لا يمكن تثبيت حزم npm من هنا بعد."
                        else -> "حزم npm غير مهيأة في وضع JavaScript داخل WebView؛ هذا الوضع يشغّل JavaScript المتصفح فقط."
                    })
                    OutlinedTextField(value = packageName, onValueChange = { packageName = it }, singleLine = true, label = { Text("اسم الحزمة") }, enabled = !busyPackage)
                }
            },
            confirmButton = {
                TextButton(enabled = !busyPackage && packageName.isNotBlank() && language in listOf(StudioLanguage.PYTHON, StudioLanguage.GO), onClick = {
                    scope.launch {
                        busyPackage = true
                        output = "جارٍ تجهيز الحزمة…"
                        try {
                            output = installStudioPackage(context, workspace, language, packageName.trim())
                        } catch (error: Exception) {
                            output = "فشل تثبيت الحزمة: ${error.message ?: error.javaClass.simpleName}"
                        } finally {
                            busyPackage = false
                            showPackageDialog = false
                            packageName = ""
                        }
                    }
                }) { Text(if (busyPackage) "جارٍ التثبيت…" else "تثبيت") }
            },
            dismissButton = { TextButton(onClick = { showPackageDialog = false }, enabled = !busyPackage) { Text("إغلاق") } }
        )
    }
}

@Composable
private fun GlassActionButton(
    label: String,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) accent.copy(alpha = if (enabled) 0.18f else 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.58f else 0.25f),
        contentColor = if (highlighted) accent else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = if (enabled) 0.28f else 0.10f)),
        tonalElevation = 4.dp,
        shadowElevation = 5.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            icon()
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun GlassPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.20f))
    ) { content() }
}

private suspend fun runNodeStudio(runtime: NodeRuntime, workspace: File, code: String): Int = withContext(Dispatchers.IO) {
    workspace.mkdirs()
    runtime.stopServer()
    File(workspace, "m1d_user.mjs").writeText(code)
    val entry = File(workspace, "m1d_runner.cjs")
    entry.writeText(
        """'use strict';
const fs = require('fs');
const path = require('path');
const http = require('http');
const logFile = path.join(__dirname, '.m1d_console.log');
fs.writeFileSync(logFile, '');
const append = (kind, args) => {
  const line = '[' + kind + '] ' + args.map(v => {
    try { return typeof v === 'string' ? v : JSON.stringify(v); } catch (_) { return String(v); }
  }).join(' ');
  fs.appendFileSync(logFile, line + '\n');
  process.stdout.write(line + '\n');
};
for (const kind of ['log', 'info', 'warn', 'error']) console[kind] = (...args) => append(kind, args);
process.on('uncaughtException', err => append('uncaughtException', [err && (err.stack || err.message || err)]));
process.on('unhandledRejection', err => append('unhandledRejection', [err && (err.stack || err.message || err)]));
import('url').then(({ pathToFileURL }) => import(pathToFileURL(path.join(__dirname, 'm1d_user.mjs')).href))
  .catch(err => append('importError', [err && (err.stack || err.message || err)]));
const server = http.createServer((req, res) => {
  if (req.url === '/__m1d_console') {
    res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8', 'Cache-Control': 'no-store' });
    try { res.end(fs.readFileSync(logFile, 'utf8')); } catch (_) { res.end(''); }
    return;
  }
  res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' });
  res.end('<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><style>body{background:#071329;color:#e5efff;font:14px monospace;padding:14px}pre{white-space:pre-wrap;overflow-wrap:anywhere}</style><h3>M1D Node.js Console</h3><pre id="log">Waiting…</pre><script>async function poll(){try{document.getElementById("log").textContent=await(await fetch("/__m1d_console",{cache:"no-store"})).text()}catch(e){document.getElementById("log").textContent=String(e)}setTimeout(poll,650)}poll()</script>');
});
server.listen(Number(process.env.PORT || 0), '127.0.0.1');
""".trimIndent()
    )
    runtime.startServer(workspace.absolutePath, entryFile = entry.name, port = 0)
}

private suspend fun runStudioCode(
    context: Context,
    workspace: File,
    language: StudioLanguage,
    code: String,
    onProcess: (Process?) -> Unit
): String = withContext(Dispatchers.IO) {
    workspace.mkdirs()
    val source = File(workspace, "main.${language.extension}")
    source.writeText(code)
    val env = mutableMapOf(
        "HOME" to context.filesDir.absolutePath,
        "TMPDIR" to context.cacheDir.absolutePath,
        "PATH" to (System.getenv("PATH") ?: "")
    )
    val command = when (language) {
        StudioLanguage.PYTHON -> {
            if (!PythonDependencyManager.isPythonReady(context)) return@withContext "محرك Python غير مثبت. افتح إدارة الاعتماديات لتنزيل Python أولًا."
            val python = PythonDependencyManager.getPythonExecutablePath(context)
            val home = PythonDependencyManager.getPythonHome(context)
            val linker = PythonDependencyManager.getMuslLinkerPath(context)
                ?: return@withContext "مشغل musl غير متاح؛ أعد تنزيل بيئة Python."
            env["PYTHONHOME"] = home
            env["PYTHONPATH"] = "${File(workspace, ".pypackages").absolutePath}:${workspace.absolutePath}"
            env["LD_LIBRARY_PATH"] = File(home, "lib").absolutePath
            listOf(linker, "--library-path", File(home, "lib").absolutePath, python, source.absolutePath)
        }
        StudioLanguage.NODE_JS -> return@withContext "استخدم مسار Node.js المخصص في Code Studio."
        StudioLanguage.PHP -> {
            if (!WordPressDependencyManager.isPhpReady(context)) return@withContext "محرك PHP غير مثبت. افتح إدارة الاعتماديات لتنزيل PHP أولًا."
            val php = WordPressDependencyManager.getPhpExecutablePath(context)
            env["LD_LIBRARY_PATH"] = File(php).parentFile?.absolutePath.orEmpty()
            listOf(php, source.absolutePath)
        }
        StudioLanguage.GO -> {
            if (!GoToolchainManager.isGoReady(context)) return@withContext "أداة Go غير مثبتة أو غير جاهزة. نزّل Go toolchain من إدارة الاعتماديات أولًا."
            val goRoot = GoToolchainManager.getGoRoot(context)
            val goPath = GoToolchainManager.getGoPath(context)
            env["GOROOT"] = goRoot.absolutePath
            env["GOPATH"] = goPath.absolutePath
            env["GOCACHE"] = GoToolchainManager.getBuildCacheDir(context).absolutePath
            env["GOMODCACHE"] = GoToolchainManager.getModCacheDir(context).absolutePath
            env["GOTOOLCHAIN"] = "local"
            env["CGO_ENABLED"] = "0"
            listOf(GoToolchainManager.getGoBinary(context).absolutePath, "run", source.name)
        }
        else -> return@withContext "هذه اللغة تعمل في معاينة المتصفح ولا تحتاج إلى عملية نظام."
    }
    val launch = HostProcessLauncher.start(context, command, env, workspace, runtimeLabel = language.label)
    val process = launch.process ?: return@withContext "تعذر تشغيل المحرك: ${launch.error ?: "سبب غير معروف"}"
    android.os.Handler(android.os.Looper.getMainLooper()).post { onProcess(process) }
    val stdout = StringBuffer()
    val stderr = StringBuffer()
    val outThread = thread(isDaemon = true, name = "m1d-stdout") {
        runCatching { process.inputStream.bufferedReader().useLines { lines -> lines.forEach { stdout.append(it).append('\n') } } }
    }
    val errThread = thread(isDaemon = true, name = "m1d-stderr") {
        runCatching { process.errorStream.bufferedReader().useLines { lines -> lines.forEach { stderr.append(it).append('\n') } } }
    }
    val exit = process.waitFor()
    outThread.join(1200)
    errThread.join(1200)
    val result = buildString {
        if (stdout.isNotBlank()) append(stdout.toString())
        if (stderr.isNotBlank()) {
            if (isNotEmpty()) append('\n')
            append("[stderr]\n").append(stderr.toString())
        }
        append("\n[Exit code: ").append(exit).append("]")
    }
    result.take(24000)
}

private suspend fun installStudioPackage(
    context: Context,
    workspace: File,
    language: StudioLanguage,
    packageName: String
): String = withContext(Dispatchers.IO) {
    workspace.mkdirs()
    when (language) {
        StudioLanguage.PYTHON -> {
            if (!packageName.matches(Regex("^[A-Za-z0-9_.-]+(==[A-Za-z0-9_.+!-]+)?$"))) return@withContext "اسم الحزمة غير صالح. استخدم اسم PyPI فقط دون أوامر إضافية."
            if (!PythonDependencyManager.isPythonReady(context)) return@withContext "محرك Python غير جاهز. نزّله أولًا من إدارة الاعتماديات."
            val req = File(workspace, "requirements.txt")
            val existing = if (req.exists()) req.readLines() else emptyList()
            if (existing.none { it.trim().equals(packageName, ignoreCase = true) }) req.appendText("$packageName\n")
            val logs = StringBuffer()
            val ok = PythonDependencyManager.installRequirements(context, workspace) { line ->
                if (logs.length < 16000) logs.append(line).append('\n')
            }
            (if (ok) "تم تثبيت الحزمة أو التحقق من وجودها.\n" else "لم يكتمل تثبيت الحزمة.\n") + logs.toString().takeLast(16000)
        }
        StudioLanguage.GO -> {
            if (!packageName.matches(Regex("^[A-Za-z0-9._/-]+(@[A-Za-z0-9._+-]+)?$")) || packageName.startsWith("-")) return@withContext "مسار وحدة Go غير صالح."
            if (!GoToolchainManager.isGoReady(context)) return@withContext "Go toolchain غير مثبت."
            val mod = File(workspace, "go.mod")
            val goBin = GoToolchainManager.getGoBinary(context).absolutePath
            val root = GoToolchainManager.getGoRoot(context).absolutePath
            val path = GoToolchainManager.getGoPath(context).absolutePath
            val env = mapOf("GOROOT" to root, "GOPATH" to path, "GOCACHE" to GoToolchainManager.getBuildCacheDir(context).absolutePath, "GOMODCACHE" to GoToolchainManager.getModCacheDir(context).absolutePath, "GOTOOLCHAIN" to "local", "CGO_ENABLED" to "0")
            if (!mod.exists()) {
                val init = runCommandCapture(context, listOf(goBin, "mod", "init", "m1d.local/workspace"), env, workspace)
                if (!init.second) return@withContext "تعذر إنشاء go.mod:\n${init.first}"
            }
            val result = runCommandCapture(context, listOf(goBin, "get", packageName), env, workspace)
            result.first
        }
        else -> "مدير الحزم لهذه اللغة غير متوفر حاليًا داخل Code Studio."
    }
}

private suspend fun runCommandCapture(context: Context, command: List<String>, env: Map<String, String>, cwd: File): Pair<String, Boolean> = withContext(Dispatchers.IO) {
    val launch = HostProcessLauncher.start(context, command, env, cwd, runtimeLabel = "Package Manager")
    val process = launch.process ?: return@withContext (launch.error ?: "تعذر بدء العملية") to false
    val stdout = StringBuffer()
    val stderr = StringBuffer()
    val outThread = thread(isDaemon = true) { runCatching { process.inputStream.bufferedReader().forEachLine { stdout.append(it).append('\n') } } }
    val errThread = thread(isDaemon = true) { runCatching { process.errorStream.bufferedReader().forEachLine { stderr.append(it).append('\n') } } }
    val exit = process.waitFor()
    outThread.join(1200)
    errThread.join(1200)
    val text = (stdout.toString() + if (stderr.isNotBlank()) "\n[stderr]\n$stderr" else "") + "\n[Exit code: $exit]"
    text.take(16000) to (exit == 0)
}
