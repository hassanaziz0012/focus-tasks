package app.focustasks.feature.reports

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import app.focustasks.R
import app.focustasks.core.ui.durationText
import app.focustasks.core.ui.timeText
import app.focustasks.data.settings.ReportPeriod
import java.io.File

/** One line of the picture with a bar; [fraction] is its length. */
data class ShareRow(val label: String, val value: String, val fraction: Float, val color: Int?)

data class ShareSection(val title: String, val rows: List<ShareRow>)

data class ShareContent(
    val title: String,
    val period: String,
    val total: String,
    val summary: String,
    val sections: List<ShareSection>,
    val footer: String,
)

data class SharePalette(val background: Int, val card: Int, val text: Int, val muted: Int, val accent: Int)

private const val MAX_ROWS = 24

/** The text of the picture: totals, projects, top tasks and, for one day, its schedule. */
@Composable
fun shareContent(state: ReportsUiState): ShareContent? {
    val report = state.report ?: return null
    val projects = report.byProject.take(MAX_ROWS).map {
        ShareRow(shareName(it, R.string.reports_no_project), durationText(it.millis), it.fraction, it.color)
    }
    val top = report.byTask.firstOrNull()?.millis?.coerceAtLeast(1) ?: 1
    val tasks = report.byTask.take(5).map {
        ShareRow(shareName(it, R.string.reports_no_task), durationText(it.millis), it.millis.toFloat() / top, it.color)
    }
    val schedule = if (report.period != ReportPeriod.DAY) emptyList() else {
        report.timeline.rows.flatMap { it.bars }.distinctBy { it.from to it.to }.sortedBy { it.from }.take(MAX_ROWS).map {
            val from = state.calendar.localTime(it.from)
            val to = state.calendar.localTime(it.to)
            ShareRow(
                "${timeText(from.hour * 60 + from.minute)} – ${timeText(to.hour * 60 + to.minute)}",
                it.task ?: it.project ?: stringResource(R.string.reports_no_task),
                0f,
                it.color,
            )
        }
    }
    return ShareContent(
        title = stringResource(R.string.reports_share_title),
        period = if (report.period == ReportPeriod.DAY) patternText(report.range.from, "EEEEdMMMMy") else rangeLabel(report, state.today),
        total = durationText(report.totals.focusedMillis),
        summary = pluralStringResource(R.plurals.reports_pomodoros, report.totals.pomodoros, report.totals.pomodoros) + " · " +
            pluralStringResource(R.plurals.reports_tasks_done, report.totals.tasks, report.totals.tasks),
        sections = listOf(
            ShareSection(stringResource(R.string.reports_schedule), schedule),
            ShareSection(stringResource(R.string.reports_by_project), projects),
            ShareSection(stringResource(R.string.reports_by_task), tasks),
        ).filter { it.rows.isNotEmpty() },
        footer = stringResource(R.string.app_name),
    )
}

private const val WIDTH = 1080
private const val MARGIN = 64f
private const val ROW = 84f

/** Draws the picture. Its height follows the content. */
fun drawShareImage(content: ShareContent, palette: SharePalette): Bitmap {
    val height = 420 + content.sections.sumOf { 120 + (it.rows.size * ROW).toInt() + 32 } + 100
    val bitmap = createBitmap(WIDTH, height)
    val canvas = Canvas(bitmap)
    canvas.drawColor(palette.background)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun text(value: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, max: Float, end: Boolean = false) {
        val own = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            textAlign = if (end) Paint.Align.RIGHT else Paint.Align.LEFT
        }
        canvas.drawText(TextUtils.ellipsize(value, own, max, TextUtils.TruncateAt.END).toString(), x, y, own)
    }

    val inner = WIDTH - 2 * MARGIN
    text(content.title, MARGIN, 100f, 44f, palette.accent, bold = true, max = inner)
    text(content.period, MARGIN, 160f, 40f, palette.muted, max = inner)
    text(content.total, MARGIN, 290f, 120f, palette.text, bold = true, max = inner)
    text(content.summary, MARGIN, 360f, 40f, palette.muted, max = inner)

    var y = 420f
    content.sections.forEach { section ->
        val sectionHeight = 120 + section.rows.size * ROW
        paint.color = palette.card
        canvas.drawRoundRect(RectF(32f, y, WIDTH - 32f, y + sectionHeight), 48f, 48f, paint)
        text(section.title, MARGIN, y + 70f, 40f, palette.text, bold = true, max = inner)
        var rowY = y + 110f
        section.rows.forEach { row ->
            paint.color = row.color ?: palette.accent
            canvas.drawCircle(MARGIN + 10, rowY + 22, 10f, paint)
            // A schedule row has no bar: the time is short and the name long.
            val valueWidth = if (row.fraction > 0) 240f else inner - 420f
            text(row.label, MARGIN + 36, rowY + 36, 36f, palette.text, max = inner - valueWidth - 56)
            text(row.value, WIDTH - MARGIN, rowY + 36, 36f, palette.muted, max = valueWidth, end = true)
            if (row.fraction > 0) {
                val width = (inner - 36) * row.fraction.coerceIn(0f, 1f)
                canvas.drawRoundRect(RectF(MARGIN + 36, rowY + 52, MARGIN + 36 + width, rowY + 64), 6f, 6f, paint)
            }
            rowY += ROW
        }
        y += sectionHeight + 32
    }
    text(content.footer, MARGIN, height - 40f, 32f, palette.muted, max = inner)
    return bitmap
}

/** Writes the picture to the shared cache folder (see `res/xml/file_paths.xml`). */
fun writeShareImage(context: Context, content: ShareContent, palette: SharePalette): Uri {
    val file = File(context.cacheDir, "shared/report.png")
    file.parentFile?.mkdirs()
    val bitmap = drawShareImage(content, palette)
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
    return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}

fun shareImage(context: Context, uri: Uri) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The chooser's preview needs the permission too.
    send.clipData = ClipData.newRawUri("", uri)
    context.startActivity(Intent.createChooser(send, context.getString(R.string.reports_share)))
}
