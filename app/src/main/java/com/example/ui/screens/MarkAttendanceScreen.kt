package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AttendanceStatus
import com.example.data.SchoolClasses
import com.example.data.Student
import com.example.ui.MarkAttendanceUiState
import com.example.ui.components.StudentInitialsAvatar
import com.example.ui.theme.AttendProThemeDefaults
import com.example.ui.theme.MonoSmallStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkAttendanceScreen(
    allStudents: List<Student>,
    state: MarkAttendanceUiState,
    onSelectDate: (String) -> Unit,
    onSelectClass: (String) -> Unit,
    onSetStatus: (String, AttendanceStatus) -> Unit,
    onMarkAllPresent: () -> Unit,
    onSaveAttendance: () -> Unit
) {
    val semantic = AttendProThemeDefaults.semantic
    var showDatePicker by remember { mutableStateOf(false) }
    var classDropdownExpanded by remember { mutableStateOf(false) }

    val availableClasses = remember(allStudents) {
        (SchoolClasses.DEFAULT_CLASSES + allStudents.map { it.classSection }).distinct().sorted()
    }
    val classStudents = remember(allStudents, state.selectedClass) {
        allStudents.filter { it.classSection == state.selectedClass }
    }

    val counts = remember(classStudents, state.draftStatuses) {
        var p = 0
        var a = 0
        var l = 0
        var lv = 0
        classStudents.forEach { stu ->
            when (state.draftStatuses[stu.id] ?: AttendanceStatus.PRESENT) {
                AttendanceStatus.PRESENT -> p++
                AttendanceStatus.ABSENT -> a++
                AttendanceStatus.LATE -> l++
                AttendanceStatus.LEAVE -> lv++
            }
        }
        listOf(p, a, l, lv)
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Heading
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.mark_attendance_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.mark_attendance_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Date & Class Selectors
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 1.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { showDatePicker = true }
                                .testTag("attendance_date_picker")
                        ) {
                            OutlinedTextField(
                                value = state.selectedDateIso,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(stringResource(R.string.label_date)) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.CalendarToday,
                                        contentDescription = "Choose date",
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                enabled = false,
                                modifier = Modifier.fillMaxWidth(),
                                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                    disabledTextColor = MaterialTheme.colorScheme.onSurface,
                                    disabledBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                    disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    disabledTrailingIconColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }

                        ExposedDropdownMenuBox(
                            expanded = classDropdownExpanded,
                            onExpandedChange = { classDropdownExpanded = !classDropdownExpanded },
                            modifier = Modifier.weight(1f)
                        ) {
                            OutlinedTextField(
                                value = SchoolClasses.displayName(state.selectedClass),
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(stringResource(R.string.label_class_section)) },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = classDropdownExpanded)
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .menuAnchor()
                                    .fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = classDropdownExpanded,
                                onDismissRequest = { classDropdownExpanded = false }
                            ) {
                                availableClasses.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(SchoolClasses.displayName(option)) },
                                        onClick = {
                                            onSelectClass(option)
                                            classDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Live Counts & Mark All Present
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CountPill("P: ${counts[0]}", semantic.successContainer, semantic.onSuccessContainer)
                        CountPill("A: ${counts[1]}", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                        CountPill("L: ${counts[2]}", semantic.warningContainer, semantic.onWarningContainer)
                        CountPill("Lv: ${counts[3]}", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable(onClick = onMarkAllPresent)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("mark_all_present_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "All Present",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Save Confirmation Audit Banner
            item {
                AnimatedVisibility(visible = state.savedBannerMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = semantic.successContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Verified,
                                contentDescription = null,
                                tint = semantic.onSuccessContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "Attendance Saved for ${SchoolClasses.displayName(state.selectedClass)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = semantic.onSuccessContainer
                                )
                                Text(
                                    text = state.savedBannerMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = semantic.onSuccessContainer
                                )
                            }
                        }
                    }
                }
            }

            // Student List
            if (classStudents.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No students enrolled in ${SchoolClasses.displayName(state.selectedClass)} yet. Add students from the Students tab.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                }
            } else {
                items(classStudents, key = { it.id }) { student ->
                    val currentStatus = state.draftStatuses[student.id] ?: AttendanceStatus.PRESENT
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 1.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                StudentInitialsAvatar(
                                    name = student.name,
                                    colorIndex = student.avatarColorIndex,
                                    size = 44.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = student.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Roll #${student.roll}",
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = currentStatus.displayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when (currentStatus) {
                                        AttendanceStatus.PRESENT -> semantic.success
                                        AttendanceStatus.ABSENT -> MaterialTheme.colorScheme.error
                                        AttendanceStatus.LATE -> semantic.warning
                                        AttendanceStatus.LEAVE -> MaterialTheme.colorScheme.secondary
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AttendanceStatus.entries.forEach { status ->
                                    val selected = status == currentStatus
                                    val activeBg = when (status) {
                                        AttendanceStatus.PRESENT -> semantic.success
                                        AttendanceStatus.ABSENT -> MaterialTheme.colorScheme.error
                                        AttendanceStatus.LATE -> semantic.warning
                                        AttendanceStatus.LEAVE -> MaterialTheme.colorScheme.secondary
                                    }
                                    val activeFg = when (status) {
                                        AttendanceStatus.PRESENT -> semantic.onSuccess
                                        AttendanceStatus.ABSENT -> MaterialTheme.colorScheme.onError
                                        AttendanceStatus.LATE -> semantic.onWarning
                                        AttendanceStatus.LEAVE -> MaterialTheme.colorScheme.onSecondary
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (selected) activeBg else MaterialTheme.colorScheme.surfaceContainerLow
                                            )
                                            .then(
                                                if (selected) Modifier
                                                else Modifier.border(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                                    CircleShape
                                                )
                                            )
                                            .clickable { onSetStatus(student.id, status) }
                                            .testTag("status_${student.roll}_${status.name.lowercase()}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = status.shortLabel,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (selected) activeFg else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }

        // Sticky Save Action Bar above Bottom Nav
        Surface(
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Button(
                        onClick = onSaveAttendance,
                        enabled = !state.isSaving && classStudents.isNotEmpty(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("save_attendance_button")
                    ) {
                        if (state.isSaving) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Save,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = if (state.lastSavedRevision != null) {
                                    stringResource(R.string.update_attendance_audit)
                                } else {
                                    stringResource(R.string.save_attendance)
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                                timeZone = TimeZone.getTimeZone("UTC")
                            }
                            onSelectDate(fmt.format(Date(millis)))
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Select")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun CountPill(label: String, bg: Color, fg: Color) {
    Surface(
        shape = CircleShape,
        color = bg
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = fg,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}
