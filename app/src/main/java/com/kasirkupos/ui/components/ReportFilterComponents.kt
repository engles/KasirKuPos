package com.kasirkupos.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kasirkupos.util.formatDayKey
import com.kasirkupos.util.formatMonthKey
import com.kasirkupos.util.formatYearKey
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val idLocale = Locale("in", "ID")

object ReportDateFilterUtils {
    private val monthShortNames = listOf(
        "Jan", "Feb", "Mar", "Apr", "Mei", "Jun",
        "Jul", "Agu", "Sep", "Okt", "Nov", "Des"
    )

    fun formatDayDisplay(millis: Long): String {
        if (millis <= 0L) return "-"
        return SimpleDateFormat("dd MMM yyyy", idLocale).format(Date(millis))
    }

    fun formatMonthDisplay(millis: Long): String {
        if (millis <= 0L) return "-"
        return SimpleDateFormat("MMMM yyyy", idLocale).format(Date(millis))
    }

    fun shiftDayMillis(baseMillis: Long, deltaDays: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = baseMillis
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, deltaDays)
        }
        return cal.timeInMillis
    }

    fun shiftMonthMillis(baseMillis: Long, deltaMonths: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = baseMillis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, deltaMonths)
        }
        return cal.timeInMillis
    }

    fun monthYearMillis(year: Int, monthOneBased: Int): Long {
        val cal = Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, (monthOneBased - 1).coerceIn(0, 11))
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun extractYearAndMonth(millis: Long): Pair<Int, Int> {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return cal.get(Calendar.YEAR) to (cal.get(Calendar.MONTH) + 1)
    }

    fun extractYear(millis: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return cal.get(Calendar.YEAR)
    }

    fun shiftYearMillis(baseMillis: Long, deltaYears: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = baseMillis
            set(Calendar.MONTH, Calendar.JANUARY)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.YEAR, deltaYears)
        }
        return cal.timeInMillis
    }

    fun yearMillis(year: Int): Long = monthYearMillis(year, 1)

    fun localMillisToUtcMidnight(localMillis: Long): Long {
        val localCal = Calendar.getInstance().apply { timeInMillis = localMillis }
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(Calendar.YEAR, localCal.get(Calendar.YEAR))
            set(Calendar.MONTH, localCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, localCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return utcCal.timeInMillis
    }

    fun utcMidnightToLocalNoon(utcMillis: Long): Long {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
        val localCal = Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return localCal.timeInMillis
    }

    fun monthLabels(): List<String> = monthShortNames
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayFilterBar(
    selectedDayMillis: Long,
    onSelectDayMillis: (Long) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "day_filter"
) {
    var showDatePicker by remember { mutableStateOf(false) }
    val todayMillis = remember { System.currentTimeMillis() }
    val isToday = formatDayKey(selectedDayMillis) == formatDayKey(todayMillis)
    val labelText = remember(selectedDayMillis, isToday) {
        val formatted = ReportDateFilterUtils.formatDayDisplay(selectedDayMillis)
        if (isToday) "$formatted (Hari Ini)" else formatted
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = { onSelectDayMillis(ReportDateFilterUtils.shiftDayMillis(selectedDayMillis, -1)) },
                modifier = Modifier.testTag("${testTagPrefix}_prev_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Tanggal sebelumnya"
                )
            }

            OutlinedButton(
                onClick = { showDatePicker = true },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("${testTagPrefix}_pick_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.CalendarToday,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = { onSelectDayMillis(ReportDateFilterUtils.shiftDayMillis(selectedDayMillis, 1)) },
                modifier = Modifier.testTag("${testTagPrefix}_next_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Tanggal berikutnya"
                )
            }

            if (!isToday) {
                TextButton(
                    onClick = { onSelectDayMillis(System.currentTimeMillis()) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("${testTagPrefix}_today_btn")
                ) {
                    Text("Hari Ini", maxLines = 1)
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = ReportDateFilterUtils.localMillisToUtcMidnight(selectedDayMillis)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { utcMillis ->
                            onSelectDayMillis(ReportDateFilterUtils.utcMidnightToLocalNoon(utcMillis))
                        }
                        showDatePicker = false
                    },
                    modifier = Modifier.testTag("${testTagPrefix}_dialog_confirm")
                ) {
                    Text("Pilih")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePicker = false },
                    modifier = Modifier.testTag("${testTagPrefix}_dialog_cancel")
                ) {
                    Text("Batal")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
fun MonthFilterBar(
    selectedMonthMillis: Long,
    onSelectMonthMillis: (Long) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "month_filter"
) {
    var showMonthPicker by remember { mutableStateOf(false) }
    val currentMonthKey = remember { formatMonthKey(System.currentTimeMillis()) }
    val isCurrentMonth = formatMonthKey(selectedMonthMillis) == currentMonthKey
    val labelText = remember(selectedMonthMillis, isCurrentMonth) {
        val formatted = ReportDateFilterUtils.formatMonthDisplay(selectedMonthMillis)
        if (isCurrentMonth) "$formatted (Bulan Ini)" else formatted
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = { onSelectMonthMillis(ReportDateFilterUtils.shiftMonthMillis(selectedMonthMillis, -1)) },
                modifier = Modifier.testTag("${testTagPrefix}_prev_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Bulan sebelumnya"
                )
            }

            OutlinedButton(
                onClick = { showMonthPicker = true },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("${testTagPrefix}_pick_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.DateRange,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = { onSelectMonthMillis(ReportDateFilterUtils.shiftMonthMillis(selectedMonthMillis, 1)) },
                modifier = Modifier.testTag("${testTagPrefix}_next_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Bulan berikutnya"
                )
            }

            if (!isCurrentMonth) {
                TextButton(
                    onClick = { onSelectMonthMillis(System.currentTimeMillis()) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("${testTagPrefix}_current_btn")
                ) {
                    Text("Bulan Ini", maxLines = 1)
                }
            }
        }
    }

    if (showMonthPicker) {
        MonthYearPickerDialog(
            initialMonthMillis = selectedMonthMillis,
            onDismiss = { showMonthPicker = false },
            onConfirm = { pickedMillis ->
                onSelectMonthMillis(pickedMillis)
                showMonthPicker = false
            },
            testTagPrefix = testTagPrefix
        )
    }
}

@Composable
private fun MonthYearPickerDialog(
    initialMonthMillis: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    testTagPrefix: String
) {
    val (initYear, initMonth) = remember(initialMonthMillis) {
        ReportDateFilterUtils.extractYearAndMonth(initialMonthMillis)
    }
    var pickedYear by remember(initialMonthMillis) { mutableIntStateOf(initYear) }
    var pickedMonth by remember(initialMonthMillis) { mutableIntStateOf(initMonth) }
    val months = remember { ReportDateFilterUtils.monthLabels() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih Bulan & Tahun") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Year stepper
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { pickedYear -= 1 },
                        modifier = Modifier.testTag("${testTagPrefix}_year_prev_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Tahun sebelumnya")
                    }
                    Text(
                        text = pickedYear.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = { pickedYear += 1 },
                        modifier = Modifier.testTag("${testTagPrefix}_year_next_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Tahun berikutnya")
                    }
                }

                // 3x4 Month Grid
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (rowIdx in 0 until 4) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (colIdx in 0 until 3) {
                                val monthNumber = rowIdx * 3 + colIdx + 1
                                val isSelected = pickedMonth == monthNumber
                                if (isSelected) {
                                    Button(
                                        onClick = { pickedMonth = monthNumber },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("${testTagPrefix}_month_$monthNumber")
                                    ) {
                                        Text(
                                            text = months[monthNumber - 1],
                                            textAlign = TextAlign.Center,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { pickedMonth = monthNumber },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("${testTagPrefix}_month_$monthNumber")
                                    ) {
                                        Text(
                                            text = months[monthNumber - 1],
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(ReportDateFilterUtils.monthYearMillis(pickedYear, pickedMonth)) },
                modifier = Modifier.testTag("${testTagPrefix}_dialog_confirm")
            ) {
                Text("Pilih")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("${testTagPrefix}_dialog_cancel")
            ) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun YearFilterBar(
    selectedYearMillis: Long,
    onSelectYearMillis: (Long) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "year_filter"
) {
    var showYearPicker by remember { mutableStateOf(false) }
    val currentYearKey = remember { formatYearKey(System.currentTimeMillis()) }
    val selectedYearKey = formatYearKey(selectedYearMillis)
    val isCurrentYear = selectedYearKey == currentYearKey
    val labelText = remember(selectedYearKey, isCurrentYear) {
        if (isCurrentYear) "Tahun $selectedYearKey (Tahun Ini)" else "Tahun $selectedYearKey"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = { onSelectYearMillis(ReportDateFilterUtils.shiftYearMillis(selectedYearMillis, -1)) },
                modifier = Modifier.testTag("${testTagPrefix}_prev_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Tahun sebelumnya"
                )
            }

            OutlinedButton(
                onClick = { showYearPicker = true },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("${testTagPrefix}_pick_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.DateRange,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = { onSelectYearMillis(ReportDateFilterUtils.shiftYearMillis(selectedYearMillis, 1)) },
                modifier = Modifier.testTag("${testTagPrefix}_next_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Tahun berikutnya"
                )
            }

            if (!isCurrentYear) {
                TextButton(
                    onClick = { onSelectYearMillis(System.currentTimeMillis()) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("${testTagPrefix}_current_btn")
                ) {
                    Text("Tahun Ini", maxLines = 1)
                }
            }
        }
    }

    if (showYearPicker) {
        YearPickerDialog(
            initialYear = ReportDateFilterUtils.extractYear(selectedYearMillis),
            onDismiss = { showYearPicker = false },
            onConfirm = { pickedYear ->
                onSelectYearMillis(ReportDateFilterUtils.yearMillis(pickedYear))
                showYearPicker = false
            },
            testTagPrefix = testTagPrefix
        )
    }
}

@Composable
private fun YearPickerDialog(
    initialYear: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
    testTagPrefix: String
) {
    var pickedYear by remember(initialYear) { mutableIntStateOf(initialYear) }
    var pageStartYear by remember(initialYear) { mutableIntStateOf(initialYear - 4) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih Tahun") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { pageStartYear -= 9 },
                        modifier = Modifier.testTag("${testTagPrefix}_page_prev_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Rentang tahun sebelumnya")
                    }
                    Text(
                        text = "$pageStartYear – ${pageStartYear + 8}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = { pageStartYear += 9 },
                        modifier = Modifier.testTag("${testTagPrefix}_page_next_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Rentang tahun berikutnya")
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (rowIdx in 0 until 3) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (colIdx in 0 until 3) {
                                val yr = pageStartYear + rowIdx * 3 + colIdx
                                val isSelected = pickedYear == yr
                                if (isSelected) {
                                    Button(
                                        onClick = { pickedYear = yr },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("${testTagPrefix}_year_$yr")
                                    ) {
                                        Text(yr.toString(), fontWeight = FontWeight.Bold)
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { pickedYear = yr },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("${testTagPrefix}_year_$yr")
                                    ) {
                                        Text(yr.toString())
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(pickedYear) },
                modifier = Modifier.testTag("${testTagPrefix}_dialog_confirm")
            ) {
                Text("Pilih")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("${testTagPrefix}_dialog_cancel")
            ) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun ReportInvoiceHistoryToggleRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    invoiceCount: Int,
    modifier: Modifier = Modifier,
    testTag: String = "invoice_history_toggle"
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (checked) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (checked) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ReceiptLong,
                contentDescription = "Ikon Riwayat Per Nota",
                tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Tampilkan Riwayat Per Nota",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (checked) {
                        "Rincian $invoiceCount nota ditampilkan di layar & PDF"
                    } else {
                        "Disembunyikan (ringkasan saja) di layar & PDF"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = null
            )
        }
    }
}
