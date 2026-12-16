package id.guiltyears

import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Catatan crash di dalam aplikasi.
 *
 * Kalau GuiltyEars berhenti sendiri (force close), penyebabnya ditulis ke
 * file di penyimpanan internal aplikasi. Pas aplikasi dibuka lagi,
 * [CrashLogDialog] menawarkan log itu untuk dikirim sekali tap lewat
 * share sheet Android — jadi tidak perlu colok kabel / buka logcat.
 *
 * Sengaja sederhana: tanpa izin baru, tanpa jaringan, tanpa SDK pihak
 * ketiga. Log tidak pernah dikirim ke mana pun kecuali pengguna sendiri
 * yang memilih tujuan di share sheet.
 */
object CrashLog {

    private const val DIR_NAME = "crash"
    private const val FILE_NAME = "last-crash.txt"
    private const val SENT_FILE_NAME = "last-crash-sent.txt"

    /** Share sheet / clipboard tidak perlu menampung log raksasa. */
    private const val MAX_LOG_CHARS = 50_000

    @Volatile
    private var installed = false

    /** Dialog cukup muncul sekali per proses, biar tidak mengganggu. */
    @Volatile
    var shownThisProcess = false

    private fun crashFile(context: Context): File =
        File(File(context.filesDir, DIR_NAME), FILE_NAME)

    /**
     * Pasang handler seawal mungkin (dari `attachBaseContext`). Handler
     * lama tetap dipanggil setelah log ditulis, jadi perilaku crash-nya
     * tidak berubah sama sekali — aplikasi tetap berhenti seperti biasa.
     */
    fun install(context: Context) {
        if (installed) return
        installed = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Best-effort: menulis log tidak boleh ikut crash.
            runCatching { write(context, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val stack = StringWriter().also { writer ->
            PrintWriter(writer).use { error.printStackTrace(it) }
        }.toString()
        val now = Date()
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(now)
        val text = buildString {
            appendLine("GuiltyEars crash log")
            appendLine("Waktu: $timestamp (${now.time})")
            appendLine("Versi aplikasi: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Paket: ${context.packageName}")
            appendLine("Perangkat: ${Build.MANUFACTURER} ${Build.BRAND} ${Build.MODEL} (${Build.DEVICE}/${Build.PRODUCT})")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(stack)
        }
        val file = crashFile(context)
        file.parentFile?.mkdirs()
        // Tulis + sync sekarang juga: prosesnya sebentar lagi mati.
        FileOutputStream(file).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
            runCatching { out.fd.sync() }
        }
    }

    /** Isi log crash terakhir, atau null kalau tidak ada. */
    fun pendingLog(context: Context): String? = runCatching {
        val file = crashFile(context)
        if (!file.isFile || file.length() == 0L) null
        else file.readText(Charsets.UTF_8).take(MAX_LOG_CHARS).ifBlank { null }
    }.getOrNull()

    /**
     * Setelah log dikirim, file diganti nama (bukan dihapus) supaya dialog
     * tidak muncul lagi, tapi isinya masih ada kalau share-nya batal.
     */
    fun markSent(context: Context) {
        runCatching {
            val file = crashFile(context)
            val sent = File(file.parentFile, SENT_FILE_NAME)
            sent.delete()
            if (!file.renameTo(sent)) file.delete()
        }
    }

    fun delete(context: Context) {
        runCatching { crashFile(context).delete() }
    }
}

/**
 * Dialog sekali muncul setelah splash kalau ada log crash tersimpan.
 * Teksnya sengaja Bahasa Indonesia polos dan tidak lewat string resource:
 * ini alat bantu kirim log, bukan bagian dari UI aplikasi.
 */
@Composable
fun CrashLogDialog() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var log by remember {
        mutableStateOf(
            if (CrashLog.shownThisProcess) null
            else CrashLog.pendingLog(context).also {
                if (it != null) CrashLog.shownThisProcess = true
            },
        )
    }
    val text = log ?: return

    AlertDialog(
        onDismissRequest = { log = null },
        title = { Text("Aplikasinya sempat crash") },
        text = {
            Column {
                Text(
                    "Terakhir kali dibuka, GuiltyEars berhenti sendiri. " +
                        "Log penyebabnya tersimpan di HP ini — kirim log-nya " +
                        "biar bisa diperbaiki, sekali tap saja.",
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = text.take(1_500),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp)
                        .verticalScroll(rememberScrollState()),
                )
                Spacer(Modifier.height(4.dp))
                Row {
                    TextButton(onClick = {
                        val copied = runCatching {
                            clipboard.setText(AnnotatedString(text))
                        }.isSuccess
                        runCatching {
                            Toast.makeText(
                                context,
                                if (copied) "Log tersalin" else "Gagal menyalin log",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }) { Text("Salin") }
                    TextButton(onClick = {
                        CrashLog.delete(context)
                        log = null
                    }) { Text("Hapus") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val sent = runCatching {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Log crash GuiltyEars")
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(intent, "Kirim log crash"))
                }.isSuccess
                if (sent) {
                    CrashLog.markSent(context)
                    log = null
                } else {
                    runCatching {
                        Toast.makeText(
                            context,
                            "Tidak bisa membuka menu kirim, coba Salin saja",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }) { Text("Kirim log") }
        },
        dismissButton = {
            // "Nanti": file-nya tetap ada, dialog muncul lagi pas aplikasi
            // dibuka berikutnya.
            TextButton(onClick = { log = null }) { Text("Nanti") }
        },
    )
}
