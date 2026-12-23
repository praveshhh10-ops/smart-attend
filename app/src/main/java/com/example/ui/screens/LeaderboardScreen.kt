package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.SchoolClasses
import com.example.data.Student
import com.example.ui.components.StudentInitialsAvatar
import com.example.ui.theme.AttendProThemeDefaults
import com.example.ui.theme.MonoSmallStyle

fun rankStudentsByAttendance(students: List<Student>): List<Student> =
    students.sortedWith(
        compareByDescending<Student> { it.attendanceRate }
            .thenByDescending { it.presentDays }
            .thenBy { it.name.lowercase() }
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaderboardScreen(
    students: List<Student>,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val semantic = AttendProThemeDefaults.semantic
    var selectedClass by remember { mutableStateOf("ALL") }
    var selectedStudent by remember { mutableStateOf<Pair<Int, Student>?>(null) }

    val availableClasses = remember(students) {
        (SchoolClasses.DEFAULT_CLASSES + students.map { it.classSection }).distinct().sorted()
    }

    val ranked = remember(students, selectedClass) {
        val scoped = if (selectedClass == "ALL") {
            students
        } else {
            students.filter { it.classSection == selectedClass }
        }
        rankStudentsByAttendance(scoped)
    }

    val topThree = ranked.take(3)
    val rest = if (ranked.size > 3) ranked.drop(3) else emptyList()

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header Row with Back Navigation
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("leaderboard_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.leaderboard_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.leaderboard_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = semantic.warningContainer
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.EmojiEvents,
                                contentDescription = "Top attendance trophy",
                                tint = semantic.onWarningContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            // Class Filter Chips
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        val active = selectedClass == "ALL"
                        FilterChip(
                            selected = active,
                            onClick = { selectedClass = "ALL" },
                            label = { Text("All Classes") },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = active,
                                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.testTag("leaderboard_filter_all")
                        )
                    }
                    items(availableClasses) { cls ->
                        val active = selectedClass == cls
                        FilterChip(
                            selected = active,
                            onClick = { selectedClass = cls },
                            label = { Text(SchoolClasses.shortDisplayName(cls)) },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = active,
                                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.testTag("leaderboard_filter_$cls")
                        )
                    }
                }
            }

            if (ranked.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Groups,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "No ranked students yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Enroll students and mark attendance to build the leaderboard.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                // Top 3 Podium Card
                item {
                    PodiumCard(
                        topThree = topThree,
                        onStudentClick = { rank, student -> selectedStudent = rank to student }
                    )
                }

                // Full Rankings List Heading
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (rest.isEmpty()) "All Rankings" else "Full Rankings",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${ranked.size} student${if (ranked.size == 1) "" else "s"}",
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                val listEntries = ranked
                itemsIndexed(listEntries, key = { _, stu -> "rank_${stu.id}" }) { index, student ->
                    val rank = index + 1
                    LeaderboardRowCard(
                        rank = rank,
                        student = student,
                        onClick = { selectedStudent = rank to student }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    // Student Rank Detail Sheet
    selectedStudent?.let { (rank, stu) ->
        val isLow = stu.attendanceRate < 75L
        ModalBottomSheet(
            onDismissRequest = { selectedStudent = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    StudentInitialsAvatar(
                        name = stu.name,
                        colorIndex = stu.avatarColorIndex,
                        size = 56.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stu.name,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Roll #${stu.roll} • ${SchoolClasses.displayName(stu.classSection)}",
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    RankBadgePill(rank = rank)
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Attendance Score",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${stu.attendanceRate}%",
                                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                                color = if (isLow) semantic.warning else semantic.success
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (stu.attendanceRate.toFloat() / 100f).coerceIn(0f, 1f) },
                            color = if (isLow) semantic.warning else semantic.success,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape)
                        )
                        Text(
                            text = "${stu.presentDays} present out of ${stu.totalDays} recorded days",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Phone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stu.parentPhone.ifBlank { "No parent contact saved" },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun PodiumCard(
    topThree: List<Student>,
    onStudentClick: (rank: Int, student: Student) -> Unit
) {
    val first = topThree.getOrNull(0)
    val second = topThree.getOrNull(1)
    val third = topThree.getOrNull(2)

    val gold = Color(0xFFF5B700)
    val silver = Color(0xFFB8C2D6)
    val bronze = Color(0xFFD08B5B)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondary,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.secondary,
                            MaterialTheme.colorScheme.primary
                        )
                    )
                )
                .padding(horizontal = 14.dp, vertical = 20.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "TOP ATTENDANCE LEADERS",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                    color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.85f)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    // #2 Silver
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                        if (second != null) {
                            PodiumColumn(
                                rank = 2,
                                student = second,
                                accentColor = silver,
                                pedestalHeight = 56.dp,
                                onClick = { onStudentClick(2, second) }
                            )
                        }
                    }

                    // #1 Gold
                    Box(modifier = Modifier.weight(1.12f), contentAlignment = Alignment.BottomCenter) {
                        if (first != null) {
                            PodiumColumn(
                                rank = 1,
                                student = first,
                                accentColor = gold,
                                pedestalHeight = 82.dp,
                                isChampion = true,
                                onClick = { onStudentClick(1, first) }
                            )
                        }
                    }

                    // #3 Bronze
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                        if (third != null) {
                            PodiumColumn(
                                rank = 3,
                                student = third,
                                accentColor = bronze,
                                pedestalHeight = 42.dp,
                                onClick = { onStudentClick(3, third) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PodiumColumn(
    rank: Int,
    student: Student,
    accentColor: Color,
    pedestalHeight: androidx.compose.ui.unit.Dp,
    isChampion: Boolean = false,
    onClick: () -> Unit
) {
    val firstName = student.name.trim().split(Regex("\\s+")).firstOrNull().orEmpty().ifBlank { student.name }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(top = 4.dp)
            .testTag("podium_rank_$rank")
    ) {
        if (isChampion) {
            Icon(
                imageVector = Icons.Filled.EmojiEvents,
                contentDescription = "First place",
                tint = accentColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
        }
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                modifier = Modifier
                    .border(
                        width = if (isChampion) 3.dp else 2.dp,
                        color = accentColor,
                        shape = CircleShape
                    )
                    .padding(2.dp)
            ) {
                StudentInitialsAvatar(
                    name = student.name,
                    colorIndex = student.avatarColorIndex,
                    size = if (isChampion) 56.dp else 46.dp
                )
            }
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(accentColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$rank",
                    color = Color(0xFF191B23),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = firstName,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Grade ${student.classSection}",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(pedestalHeight)
                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .background(Color.White.copy(alpha = if (isChampion) 0.22f else 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${student.attendanceRate}%",
                style = (if (isChampion) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge)
                    .copy(fontFeatureSettings = "tnum"),
                color = Color.White
            )
        }
    }
}

@Composable
private fun LeaderboardRowCard(
    rank: Int,
    student: Student,
    onClick: () -> Unit
) {
    val semantic = AttendProThemeDefaults.semantic
    val isLow = student.attendanceRate < 75L
    val barColor = when {
        rank == 1 -> Color(0xFFD99B00)
        isLow -> semantic.warning
        else -> MaterialTheme.colorScheme.primary
    }
    val progress by animateFloatAsState(
        targetValue = (student.attendanceRate.toFloat() / 100f).coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 220f),
        label = "lb_bar_${student.id}"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        border = BorderStroke(
            width = if (rank <= 3) 1.25.dp else 1.dp,
            color = if (rank == 1) {
                Color(0xFFF5B700).copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("leaderboard_row_$rank")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RankBadgePill(rank = rank)

            StudentInitialsAvatar(
                name = student.name,
                colorIndex = student.avatarColorIndex,
                size = 44.dp
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = student.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${student.attendanceRate}%",
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        color = if (isLow) semantic.warning else semantic.success
                    )
                }

                Text(
                    text = "Roll #${student.roll} • Grade ${student.classSection} • ${student.presentDays}/${student.totalDays} days",
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .clip(CircleShape)
                            .background(barColor)
                    )
                }
            }
        }
    }
}

@Composable
fun RankBadgePill(rank: Int) {
    val (bg, fg) = when (rank) {
        1 -> Color(0xFFFFF0B8) to Color(0xFF7A5200)
        2 -> Color(0xFFE6ECF5) to Color(0xFF334155)
        3 -> Color(0xFFF6DFCF) to Color(0xFF6B3A18)
        else -> MaterialTheme.colorScheme.surfaceContainer to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "#$rank",
            style = MonoSmallStyle.copy(fontWeight = FontWeight.Bold),
            color = fg
        )
    }
}
