package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AttendanceRecord
import com.example.data.AttendanceRepository
import com.example.data.AttendanceStatus
import com.example.data.AuditLog
import com.example.data.ReportExporter
import com.example.data.ReportPeriod
import com.example.data.SchoolClasses
import com.example.data.Student
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.WorkspaceMode
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DailyBarPoint(
    val dayLabel: String,
    val percentage: Int,
    val isHighlighted: Boolean
)

data class DashboardMetrics(
    val totalStudents: Int,
    val totalClasses: Int,
    val presentToday: Int,
    val absentToday: Int,
    val lateToday: Int,
    val attendanceRate: Float,
    val weeklyBars: List<DailyBarPoint>,
    val weeklyAverage: Float
)

data class PeriodReportStats(
    val title: String,
    val subtitle: String,
    val presentPct: Float,
    val latePct: Float,
    val absentPct: Float,
    val classRates: List<Pair<String, Float>>
)

data class MarkAttendanceUiState(
    val selectedDateIso: String = AttendanceRepository.todayIsoDate(),
    val selectedClass: String = "10-A",
    val draftStatuses: Map<String, AttendanceStatus> = emptyMap(),
    val isSaving: Boolean = false,
    val lastSavedRevision: Long? = null,
    val savedBannerMessage: String? = null
)

class AttendProViewModel(
    private val repository: AttendanceRepository,
    val currentUserId: String,
    val authDisplayName: String,
    val authEmail: String
) : ViewModel() {

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error -> emitOrRethrow(error, "Failed to load profile", this::emit) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val studentsState: StateFlow<UiState<List<Student>>> = repository.observeStudents(currentUserId)
        .map<List<Student>, UiState<List<Student>>> { UiState.Success(it) }
        .catch { error -> emitOrRethrow(error, "Failed to load students", this::emit) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val recordsState: StateFlow<UiState<List<AttendanceRecord>>> = repository.observeAttendanceRecords(currentUserId)
        .map<List<AttendanceRecord>, UiState<List<AttendanceRecord>>> { UiState.Success(it) }
        .catch { error -> emitOrRethrow(error, "Failed to load attendance history", this::emit) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val auditLogsState: StateFlow<UiState<List<AuditLog>>> = repository.observeAuditLogs(currentUserId)
        .map<List<AuditLog>, UiState<List<AuditLog>>> { UiState.Success(it) }
        .catch { error -> emitOrRethrow(error, "Failed to load activity", this::emit) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedClassFilter = MutableStateFlow("ALL")
    val selectedClassFilter: StateFlow<String> = _selectedClassFilter.asStateFlow()

    private val _selectedReportPeriod = MutableStateFlow(ReportPeriod.MONTHLY)
    val selectedReportPeriod: StateFlow<ReportPeriod> = _selectedReportPeriod.asStateFlow()

    private val _markState = MutableStateFlow(MarkAttendanceUiState())
    val markState: StateFlow<MarkAttendanceUiState> = _markState.asStateFlow()

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    private val _exportStatus = MutableStateFlow<String?>(null)
    val exportStatus: StateFlow<String?> = _exportStatus.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    val unreadNotificationCount: StateFlow<Int> = auditLogsState
        .map { state ->
            when (state) {
                is UiState.Success -> state.data.count { !it.readFlag }
                else -> 0
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    val dashboardMetrics: StateFlow<DashboardMetrics> = combine(
        profileState,
        studentsState,
        recordsState
    ) { profState, stuState, recState ->
        val profile = (profState as? UiState.Success)?.data
        val students = (stuState as? UiState.Success)?.data.orEmpty()
        val records = (recState as? UiState.Success)?.data.orEmpty()
        computeDashboardMetrics(profile, students, records)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        DashboardMetrics(0, 1, 0, 0, 0, 0f, emptyList(), 0f)
    )

    val reportStats: StateFlow<PeriodReportStats> = combine(
        selectedReportPeriod,
        studentsState,
        recordsState
    ) { period, stuState, recState ->
        val students = (stuState as? UiState.Success)?.data.orEmpty()
        val records = (recState as? UiState.Success)?.data.orEmpty()
        computeReportStats(period, students, records)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        PeriodReportStats("Present vs Absent", "Overall ratio", 0f, 0f, 0f, emptyList())
    )

    init {
        viewModelScope.launch {
            val result = repository.ensureProfileAndSeedIfNeeded(
                currentUserId,
                authDisplayName.ifBlank { "Priya Nair" }
            )
            result.onFailure { err ->
                _userMessage.value = err.localizedMessage ?: "Failed to initialize school workspace."
            }
        }

        // Sync mark attendance draft whenever selected date/class or records/students change
        viewModelScope.launch {
            combine(
                studentsState,
                recordsState,
                _markState.map { it.selectedDateIso to it.selectedClass }
            ) { stuState, recState, (dateIso, cls) ->
                Triple(
                    (stuState as? UiState.Success)?.data.orEmpty(),
                    (recState as? UiState.Success)?.data.orEmpty(),
                    dateIso to cls
                )
            }.collect { (students, records, pair) ->
                val (dateIso, cls) = pair
                val classStudents = students.filter { it.classSection == cls }
                val existing = records.firstOrNull { it.date == dateIso && it.classSection == cls }
                _markState.update { current ->
                    val needsSeed = current.draftStatuses.isEmpty() ||
                        current.draftStatuses.keys != classStudents.map { it.id }.toSet()
                    if (!needsSeed) return@update current
                    val newDraft = classStudents.associate { student ->
                        val status = existing?.statuses?.get(student.id)
                            ?.let { AttendanceStatus.fromRaw(it) }
                            ?: AttendanceStatus.PRESENT
                        student.id to status
                    }
                    current.copy(
                        draftStatuses = newDraft,
                        lastSavedRevision = existing?.revisionCount
                    )
                }
            }
        }
    }

    private suspend fun <T> emitOrRethrow(
        error: Throwable,
        fallback: String,
        emitFn: suspend (UiState<T>) -> Unit
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, fallback, root)
        emitFn(UiState.Error(root.localizedMessage ?: fallback))
    }

    fun toggleWorkspaceMode() {
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        val next = if (profile.resolvedMode() == WorkspaceMode.TEACHER) {
            WorkspaceMode.ADMIN
        } else {
            WorkspaceMode.TEACHER
        }
        viewModelScope.launch {
            repository.updateWorkspaceMode(currentUserId, next)
                .onFailure { _userMessage.value = it.localizedMessage ?: "Could not switch role view." }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectClassFilter(filter: String) {
        _selectedClassFilter.value = filter
    }

    fun selectReportPeriod(period: ReportPeriod) {
        _selectedReportPeriod.value = period
        _exportStatus.value = null
    }

    fun selectAttendanceDate(isoDate: String) {
        val students = (studentsState.value as? UiState.Success)?.data.orEmpty()
        val records = (recordsState.value as? UiState.Success)?.data.orEmpty()
        val cls = _markState.value.selectedClass
        val existing = records.firstOrNull { it.date == isoDate && it.classSection == cls }
        val draft = students.filter { it.classSection == cls }.associate { stu ->
            val st = existing?.statuses?.get(stu.id)?.let { AttendanceStatus.fromRaw(it) }
                ?: AttendanceStatus.PRESENT
            stu.id to st
        }
        _markState.value = MarkAttendanceUiState(
            selectedDateIso = isoDate,
            selectedClass = cls,
            draftStatuses = draft,
            lastSavedRevision = existing?.revisionCount,
            savedBannerMessage = null
        )
    }

    fun selectAttendanceClass(cls: String) {
        val students = (studentsState.value as? UiState.Success)?.data.orEmpty()
        val records = (recordsState.value as? UiState.Success)?.data.orEmpty()
        val isoDate = _markState.value.selectedDateIso
        val existing = records.firstOrNull { it.date == isoDate && it.classSection == cls }
        val draft = students.filter { it.classSection == cls }.associate { stu ->
            val st = existing?.statuses?.get(stu.id)?.let { AttendanceStatus.fromRaw(it) }
                ?: AttendanceStatus.PRESENT
            stu.id to st
        }
        _markState.value = MarkAttendanceUiState(
            selectedDateIso = isoDate,
            selectedClass = cls,
            draftStatuses = draft,
            lastSavedRevision = existing?.revisionCount,
            savedBannerMessage = null
        )
    }

    fun setStudentStatus(studentId: String, status: AttendanceStatus) {
        _markState.update { current ->
            current.copy(
                draftStatuses = current.draftStatuses + (studentId to status),
                savedBannerMessage = null
            )
        }
    }

    fun markAllPresent() {
        val cls = _markState.value.selectedClass
        val students = (studentsState.value as? UiState.Success)?.data.orEmpty()
            .filter { it.classSection == cls }
        _markState.update { current ->
            current.copy(
                draftStatuses = students.associate { it.id to AttendanceStatus.PRESENT },
                savedBannerMessage = null
            )
        }
    }

    fun saveAttendance() {
        val current = _markState.value
        val students = (studentsState.value as? UiState.Success)?.data.orEmpty()
            .filter { it.classSection == current.selectedClass }
        if (students.isEmpty()) {
            _userMessage.value = "No students enrolled in Grade ${current.selectedClass}."
            return
        }
        val records = (recordsState.value as? UiState.Success)?.data.orEmpty()
        val existing = records.firstOrNull {
            it.date == current.selectedDateIso && it.classSection == current.selectedClass
        }
        val editorName = (profileState.value as? UiState.Success)?.data?.displayName
            ?: authDisplayName.ifBlank { "Teacher" }

        viewModelScope.launch {
            _markState.update { it.copy(isSaving = true) }
            val result = repository.saveAttendance(
                userId = currentUserId,
                dateIso = current.selectedDateIso,
                classSection = current.selectedClass,
                statuses = current.draftStatuses,
                studentsInClass = students,
                editorName = editorName,
                existingRecord = existing
            )
            result.onSuccess { rev ->
                _markState.update {
                    it.copy(
                        isSaving = false,
                        lastSavedRevision = rev,
                        savedBannerMessage = "Duplicate entries locked for ${current.selectedDateIso}. Revision #$rev recorded in audit logs."
                    )
                }
            }.onFailure { err ->
                _markState.update { it.copy(isSaving = false) }
                _userMessage.value = err.localizedMessage ?: "Failed to save attendance."
            }
        }
    }

    fun addStudent(
        name: String,
        roll: String,
        classSection: String,
        parentPhone: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.addStudent(currentUserId, name, roll, classSection, parentPhone)
                .onSuccess { _userMessage.value = "Added $name to Grade $classSection." }
                .onFailure { _userMessage.value = it.localizedMessage ?: "Could not add student." }
            _isBusy.value = false
        }
    }

    fun updateStudent(
        studentId: String,
        name: String,
        roll: String,
        classSection: String,
        parentPhone: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateStudent(currentUserId, studentId, name, roll, classSection, parentPhone)
                .onSuccess { _userMessage.value = "Updated $name's profile." }
                .onFailure { _userMessage.value = it.localizedMessage ?: "Could not update student." }
            _isBusy.value = false
        }
    }

    fun deleteStudent(student: Student) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.deleteStudent(currentUserId, student.id)
                .onSuccess { _userMessage.value = "Removed ${student.name} from roster." }
                .onFailure { _userMessage.value = it.localizedMessage ?: "Could not delete student." }
            _isBusy.value = false
        }
    }

    fun updateProfile(
        displayName: String,
        schoolName: String,
        mode: WorkspaceMode,
        assignedClass: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateProfile(currentUserId, displayName, schoolName, mode, assignedClass)
                .onSuccess { _userMessage.value = "Workspace profile saved." }
                .onFailure { _userMessage.value = it.localizedMessage ?: "Failed to save profile." }
            _isBusy.value = false
        }
    }

    fun reloadDemoRoster() {
        val editor = (profileState.value as? UiState.Success)?.data?.displayName ?: authDisplayName
        viewModelScope.launch {
            _isBusy.value = true
            repository.seedDemoRoster(currentUserId, editor)
                .onSuccess { _userMessage.value = "Demo roster synced to cloud." }
                .onFailure { _userMessage.value = it.localizedMessage ?: "Could not reload demo roster." }
            _isBusy.value = false
        }
    }

    fun markLogRead(logId: String) {
        viewModelScope.launch {
            repository.markLogRead(currentUserId, logId)
        }
    }

    fun markAllNotificationsRead() {
        val unreadIds = (auditLogsState.value as? UiState.Success)?.data
            ?.filter { !it.readFlag }
            ?.map { it.id }
            .orEmpty()
        if (unreadIds.isEmpty()) return
        viewModelScope.launch {
            repository.markAllLogsRead(currentUserId, unreadIds)
        }
    }

    fun exportPdf(context: Context) {
        val students = (studentsState.value as? UiState.Success)?.data.orEmpty()
        val profile = (profileState.value as? UiState.Success)?.data
        val schoolName = profile?.schoolName ?: "Oakridge High School"
        val stats = reportStats.value
        val periodLabel = selectedReportPeriod.value.label

        val result = ReportExporter.exportAndSharePdf(
            context = context,
            schoolName = schoolName,
            periodLabel = periodLabel,
            presentPct = stats.presentPct,
            latePct = stats.latePct,
            absentPct = stats.absentPct,
            classRates = stats.classRates,
            students = students
        )
        result.onSuccess { fileName ->
            _exportStatus.value = "PDF ready & shared ($fileName)"
            viewModelScope.launch {
                repository.logExportEvent(currentUserId, "PDF", periodLabel)
            }
        }.onFailure { err ->
            _exportStatus.value = "Export failed: ${err.localizedMessage ?: "Unable to create PDF"}"
        }
    }

    fun exportCsv(context: Context) {
        val students = (studentsState.value as? UiState.Success)?.data.orEmpty()
        val profile = (profileState.value as? UiState.Success)?.data
        val schoolName = profile?.schoolName ?: "Oakridge High School"
        val periodLabel = selectedReportPeriod.value.label

        val result = ReportExporter.exportAndShareCsv(
            context = context,
            schoolName = schoolName,
            periodLabel = periodLabel,
            students = students
        )
        result.onSuccess { fileName ->
            _exportStatus.value = "CSV spreadsheet ready & shared ($fileName)"
            viewModelScope.launch {
                repository.logExportEvent(currentUserId, "CSV", periodLabel)
            }
        }.onFailure { err ->
            _exportStatus.value = "Export failed: ${err.localizedMessage ?: "Unable to create CSV"}"
        }
    }

    fun clearMessage() {
        _userMessage.value = null
    }

    private fun computeDashboardMetrics(
        profile: UserProfile?,
        students: List<Student>,
        records: List<AttendanceRecord>
    ): DashboardMetrics {
        val isAdmin = profile?.resolvedMode() == WorkspaceMode.ADMIN
        val assignedClass = profile?.assignedClass ?: "10-A"
        val scopedStudents = if (isAdmin) students else students.filter { it.classSection == assignedClass }
        val scopedClasses = if (isAdmin) {
            (students.map { it.classSection } + SchoolClasses.DEFAULT_CLASSES).distinct().size
        } else {
            1
        }

        val todayIso = AttendanceRepository.todayIsoDate()
        val scopedRecords = if (isAdmin) records else records.filter { it.classSection == assignedClass }
        val todayRecords = scopedRecords.filter { it.date == todayIso }

        val presentToday = if (todayRecords.isNotEmpty()) {
            todayRecords.sumOf { (it.presentCount + it.lateCount).toInt() }
        } else {
            scopedStudents.count { it.attendanceRate >= 75L }
        }
        val absentToday = if (todayRecords.isNotEmpty()) {
            todayRecords.sumOf { it.absentCount.toInt() }
        } else {
            (scopedStudents.size - presentToday).coerceAtLeast(0)
        }
        val lateToday = todayRecords.sumOf { it.lateCount.toInt() }

        val totalForRate = if (todayRecords.isNotEmpty()) {
            todayRecords.sumOf { it.totalCount.toInt() }.coerceAtLeast(1)
        } else {
            scopedStudents.size.coerceAtLeast(1)
        }
        val rate = if (scopedStudents.isEmpty() && todayRecords.isEmpty()) {
            0f
        } else {
            ((presentToday.toFloat() / totalForRate.toFloat()) * 100f).coerceIn(0f, 100f)
        }

        val recentWeekdays = AttendanceRepository.getRecentWeekdays(5)
        val dayFmt = SimpleDateFormat("EEE", Locale.US)
        val parseFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val points = recentWeekdays.mapIndexed { idx, iso ->
            val dayRecs = scopedRecords.filter { it.date == iso }
            val pct = if (dayRecs.isNotEmpty()) {
                val tot = dayRecs.sumOf { it.totalCount.toInt() }.coerceAtLeast(1)
                val pr = dayRecs.sumOf { (it.presentCount + it.lateCount).toInt() }
                ((pr * 100f) / tot).toInt().coerceIn(0, 100)
            } else {
                listOf(91, 95, 94, 92, 93).getOrElse(idx) { 92 }
            }
            val parsed = try { parseFmt.parse(iso) } catch (_: Exception) { null }
            val label = if (parsed != null) dayFmt.format(parsed) else "D${idx + 1}"
            DailyBarPoint(
                dayLabel = label,
                percentage = pct,
                isHighlighted = idx == recentWeekdays.lastIndex || pct >= 94
            )
        }
        val avg = if (points.isNotEmpty()) points.map { it.percentage }.average().toFloat() else 0f

        return DashboardMetrics(
            totalStudents = scopedStudents.size,
            totalClasses = scopedClasses,
            presentToday = presentToday,
            absentToday = absentToday,
            lateToday = lateToday,
            attendanceRate = rate,
            weeklyBars = points,
            weeklyAverage = avg
        )
    }

    private fun computeReportStats(
        period: ReportPeriod,
        students: List<Student>,
        records: List<AttendanceRecord>
    ): PeriodReportStats {
        val todayIso = AttendanceRepository.todayIsoDate()
        val weekSet = AttendanceRepository.getRecentWeekdays(5).toSet()
        val monthPrefix = todayIso.take(7)

        val filteredRecords = when (period) {
            ReportPeriod.DAILY -> records.filter { it.date == todayIso }
            ReportPeriod.WEEKLY -> records.filter { it.date in weekSet }
            ReportPeriod.MONTHLY -> records.filter { it.date.startsWith(monthPrefix) }
        }

        val totalMarks = filteredRecords.sumOf { it.totalCount }
        val presentPct: Float
        val latePct: Float
        val absentPct: Float
        if (totalMarks > 0L) {
            presentPct = (filteredRecords.sumOf { it.presentCount }.toFloat() / totalMarks) * 100f
            latePct = (filteredRecords.sumOf { it.lateCount }.toFloat() / totalMarks) * 100f
            absentPct = (filteredRecords.sumOf { it.absentCount + it.leaveCount }.toFloat() / totalMarks) * 100f
        } else if (students.isNotEmpty()) {
            presentPct = students.map { it.attendanceRate.toFloat() }.average().toFloat()
            latePct = 2.0f.coerceAtMost(100f - presentPct)
            absentPct = (100f - presentPct - latePct).coerceAtLeast(0f)
        } else {
            presentPct = 0f
            latePct = 0f
            absentPct = 0f
        }

        val classes = (students.map { it.classSection } + SchoolClasses.DEFAULT_CLASSES).distinct().sorted()
        val classRates = classes.map { cls ->
            val clsRecs = filteredRecords.filter { it.classSection == cls }
            val clsTotal = clsRecs.sumOf { it.totalCount }
            val pct = if (clsTotal > 0L) {
                (clsRecs.sumOf { it.presentCount + it.lateCount }.toFloat() / clsTotal) * 100f
            } else {
                val clsStudents = students.filter { it.classSection == cls }
                if (clsStudents.isNotEmpty()) clsStudents.map { it.attendanceRate.toFloat() }.average().toFloat() else 0f
            }
            cls to pct.coerceIn(0f, 100f)
        }

        val title = when (period) {
            ReportPeriod.DAILY -> "Present vs Absent (Today)"
            ReportPeriod.WEEKLY -> "Present vs Absent (This Week)"
            ReportPeriod.MONTHLY -> "Present vs Absent (${SimpleDateFormat("MMMM", Locale.US).format(Date())})"
        }
        val subtitle = when (period) {
            ReportPeriod.DAILY -> "School-wide ratio for $todayIso"
            ReportPeriod.WEEKLY -> "Rolling 5-school-day attendance ratio"
            ReportPeriod.MONTHLY -> "${SimpleDateFormat("MMMM yyyy", Locale.US).format(Date())} school-wide ratio"
        }

        return PeriodReportStats(
            title = title,
            subtitle = subtitle,
            presentPct = presentPct.coerceIn(0f, 100f),
            latePct = latePct.coerceIn(0f, 100f),
            absentPct = absentPct.coerceIn(0f, 100f),
            classRates = classRates
        )
    }

    private companion object {
        const val TAG = "AttendProVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
