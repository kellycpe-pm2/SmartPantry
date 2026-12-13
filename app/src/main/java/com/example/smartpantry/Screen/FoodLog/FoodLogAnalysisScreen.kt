package com.example.smartpantry.Screen.FoodLog

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.smartpantry.core.ExportAdGateDialog
import com.example.smartpantry.core.ShareHelper
import com.example.smartpantry.core.rememberExportRunner
import com.example.smartpantry.core.rememberFileSaver
import com.example.smartpantry.model.costText
import com.example.smartpantry.model.knownCostCount
import com.example.smartpantry.model.totalText
import com.example.smartpantry.model.unknownCostCount
import com.example.smartpantry.ui.theme.ChartDark
import com.example.smartpantry.ui.theme.ChartLight
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun FoodLogAnalysisScreen(vm: FoodLogViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.loadAnalysis() }

    val consumedColor = MaterialTheme.colorScheme.primary
    val wastedColor = MaterialTheme.colorScheme.error
    val palette = if (isSystemInDarkTheme()) ChartDark else ChartLight

    val runner = rememberExportRunner()
    val savePdf = rememberFileSaver("application/pdf", runner)

    var leaving by remember { mutableStateOf(false) }
    val goBack = { if (!leaving) { leaving = true; onBack() } }

    var showAd by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun gated(action: () -> Unit) {
        if (ShareHelper.canExportFree(context)) { ShareHelper.recordExport(context); action() }
        else { pendingAction = action; showAd = true }
    }

    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(goBack) { Icon(Icons.Default.ArrowBack, "Back") }
            BackHandler { goBack() }
            Text("Analysis", style = MaterialTheme.typography.titleLarge)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {                      // period (always valid)
            listOf(7, 30, 90).forEach { FilterChip(vm.days == it, { vm.loadAnalysis(it) }, { Text("$it days") }) }
        }
        FoodLogOfflineBanner(
            vm = vm,
            isAnalysis = true
        )

        if (vm.refreshing || vm.foodLogIsSyncing) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 3.dp
                )
            }
        }


        val wastedRecords = vm.wasted()
        val knownCostCount = wastedRecords.knownCostCount()
        val unknownCostCount = wastedRecords.unknownCostCount()

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SummaryCard(
                "Consumed",
                vm.consumed().totalText(),
                Modifier.weight(1f)
            )

            SummaryCard(
                "Wasted",
                wastedRecords.totalText(),
                Modifier.weight(1f)
            )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "Estimated Financial Loss",
                    style = MaterialTheme.typography.labelMedium
                )

                Text(
                    wastedRecords.costText(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )

                Text(
                    "Records with known costs: $knownCostCount",
                    style = MaterialTheme.typography.bodySmall
                )

                Text(
                    "Records with unknown costs: $unknownCostCount",
                    style = MaterialTheme.typography.bodySmall
                )

                if (unknownCostCount > 0) {
                    Text(
                        "Some wasted ingredients have unknown purchase costs. Actual financial loss may be higher.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }


        // waste by category (donut)
        val cat = vm.wasteByCategory(); val catTotal = cat.sumOf { it.second }
        ChartTitle("Waste by category", "Share of waste records in each category")
        if (catTotal > 0) {
            Canvas(
                Modifier.size(160.dp).align(Alignment.CenterHorizontally)
            ) {
                var start = -90f

                cat.forEachIndexed { i, (_, v) ->
                    val sweep = (v / catTotal * 360).toFloat()

                    drawArc(
                        palette[i % palette.size],
                        start,
                        sweep,
                        false,
                        Offset(18f, 18f),
                        Size(size.width - 36f, size.height - 36f),
                        style = Stroke(36f)
                    )

                    start += sweep
                }
            }
        } else {
            Text("No wasted food records available.")
        }
        cat.forEachIndexed { i, (name, v) ->
            val pct = v / catTotal * 100
            LegendDot(palette[i % palette.size], "$name  ${if (pct < 1) "<1" else "%.0f".format(pct)}%")
        }

        // weekly bars: consumed vs wasted
        val weeks = vm.weekly(); val weekMax = weeks.maxOfOrNull { maxOf(it.second, it.third) }?.takeIf { it > 0 } ?: 1.0
        ChartTitle("Weekly", "Number of records per week (starts Monday)")
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val slot = size.width / maxOf(weeks.size, 1); val bar = slot / 3
            weeks.forEachIndexed { i, (_, cons, waste) ->
                val h1 = (cons / weekMax * size.height).toFloat(); val h2 = (waste / weekMax * size.height).toFloat()
                drawRect(consumedColor, Offset(i * slot + bar / 2, size.height - h1), Size(bar, h1))
                drawRect(wastedColor, Offset(i * slot + bar * 1.5f, size.height - h2), Size(bar, h2))
            }

        }
        Row(Modifier.fillMaxWidth()) {
            weeks.forEach {
                Text(
                    it.first.format(DateTimeFormatter.ofPattern("d MMM")),
                    Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendDot(consumedColor, "Consumed")
            LegendDot(wastedColor, "Wasted")
        }

        // monthly trend: consumed vs wasted (two lines)
        val months = vm.monthly()
        val monthMax = months.maxOfOrNull { maxOf(it.second, it.third) }?.takeIf { it > 0 } ?: 1.0
        ChartTitle("Monthly trend", "Number of records per month")
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val step = if (months.size > 1) size.width / (months.size - 1) else 0f

            fun drawSeries(color: Color, values: List<Double>) {
                val path = Path()
                values.forEachIndexed { i, v ->
                    val p = Offset(i * step, size.height - (v / monthMax * size.height).toFloat())
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                    drawCircle(color, 6f, p)
                }
                drawPath(path, color, style = Stroke(4f))
            }
            drawSeries(consumedColor, months.map { it.second })
            drawSeries(wastedColor, months.map { it.third })


        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            months.forEach { Text(it.first.month.name.take(3), style = MaterialTheme.typography.labelSmall) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LegendDot(consumedColor, "Consumed")
            LegendDot(wastedColor, "Wasted")
        }


        // ---- Export (free limit, then ad) ----
        Text("${ShareHelper.remainingFreeExports(context)} free exports left",
            style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    gated {
                        runner.run { savePdf(vm.pdfBytes(), "smartpantry_report_${LocalDate.now()}.pdf") }
                    }
                },
                enabled = !runner.busy,
                modifier = Modifier.weight(1f)
            ) { Text("Download PDF") }

            OutlinedButton(
                onClick = {
                    gated {
                        runner.run {
                            ShareHelper.shareBytes(context, vm.pdfBytes(), "application/pdf", "Food report", "pdf")
                        }
                    }
                },
                enabled = !runner.busy,
                modifier = Modifier.weight(1f)
            ) { Text("Share PDF") }
        }
        runner.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        if (showAd) ExportAdGateDialog(
            onDismiss = { showAd = false; pendingAction = null },
            onAdCompleted = { showAd = false; pendingAction?.invoke(); pendingAction = null }
        )
    }
}

@Composable
fun SummaryCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}
@Composable
private fun ChartTitle(title: String, sub: String) {
    Column(Modifier.padding(top = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}