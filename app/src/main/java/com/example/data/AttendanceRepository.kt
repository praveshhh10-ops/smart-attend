package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class AttendanceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireMatchingUid(expectedUid: String): String {
        val currentUid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google.")
        check(currentUid == expectedUid) { "Signed-in account changed; refusing cross-user access." }
        return currentUid
    }

    private fun userDoc(userId: String) = db.collection("users").document(userId)
    private fun studentsCol(userId: String) = userDoc(userId).collection("students")
    private fun recordsCol(userId: String) = userDoc(userId).collection("attendance_records")
    private fun auditLogsCol(userId: String) = userDoc(userId).collection("audit_logs")

    fun observeProfile(userId: String): Flow<UserProfile?> =
        userDoc(userId).snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else {
                    null
                }
            }
            .catch { error ->
                logFlowError(error, OperationType.GET, "users/$userId", userId)
                throw error
            }

    fun observeStudents(userId: String): Flow<List<Student>> =
        studentsCol(userId).snapshots()
            .map { snapshot ->
                snapshot.toObjects(Student::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedWith(compareBy({ it.classSection }, { it.roll.toIntOrNull() ?: Int.MAX_VALUE }, { it.name }))
            }
            .catch { error ->
                logFlowError(error, OperationType.LIST, "users/$userId/students", userId)
                throw error
            }

    fun observeAttendanceRecords(userId: String): Flow<List<AttendanceRecord>> =
        recordsCol(userId).snapshots()
            .map { snapshot ->
                snapshot.toObjects(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.date }
            }
            .catch { error ->
                logFlowError(error, OperationType.LIST, "users/$userId/attendance_records", userId)
                throw error
            }

    fun observeAuditLogs(userId: String): Flow<List<AuditLog>> =
        auditLogsCol(userId).snapshots()
            .map { snapshot ->
                snapshot.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                logFlowError(error, OperationType.LIST, "users/$userId/audit_logs", userId)
                throw error
            }

    private fun logFlowError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    suspend fun ensureProfileAndSeedIfNeeded(
        userId: String,
        defaultDisplayName: String
    ): Result<Unit> = runMutation(OperationType.WRITE, "users/$userId") {
        val uid = requireMatchingUid(userId)
        val snap = userDoc(uid).get().await()
        if (!snap.exists()) {
            val cleanName = defaultDisplayName.trim().ifBlank { "Priya Nair" }.take(100)
            userDoc(uid).set(
                mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "schoolName" to "Oakridge High School",
                    "workspaceMode" to WorkspaceMode.TEACHER.name,
                    "assignedClass" to "10-A",
                    "seeded" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            seedInitialSchoolData(uid, cleanName)
        } else {
            val isSeeded = snap.getBoolean("seeded") ?: false
            if (!isSeeded) {
                val cleanName = (snap.getString("displayName") ?: defaultDisplayName).ifBlank { "Priya Nair" }
                seedInitialSchoolData(uid, cleanName)
                userDoc(uid).update(
                    mapOf("seeded" to true, "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            }
        }
    }

    suspend fun seedDemoRoster(userId: String, editorName: String): Result<Unit> =
        runMutation(OperationType.WRITE, "users/$userId/students") {
            val uid = requireMatchingUid(userId)
            seedInitialSchoolData(uid, editorName.ifBlank { "Priya Nair" })
            userDoc(uid).update(
                mapOf("seeded" to true, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
        }

    private suspend fun seedInitialSchoolData(uid: String, editorName: String) {
        val existingStudentIds = studentsCol(uid).get().await().documents.map { it.id }.toSet()
        val existingRecordIds = recordsCol(uid).get().await().documents.map { it.id }.toSet()
        val existingLogIds = auditLogsCol(uid).get().await().documents.map { it.id }.toSet()

        val batch = db.batch()
        var hasWrites = false
        val demoStudents = listOf(
            SeedStudent("stu_101", "Aarav Sharma", "101", "10-A", "+91 98765 43210", 0L, 96L, 24L, 25L),
            SeedStudent("stu_102", "Ananya Verma", "102", "10-A", "+91 98201 11420", 1L, 98L, 24L, 25L),
            SeedStudent("stu_103", "Rohan Kulkarni", "103", "10-B", "+91 97654 22819", 2L, 89L, 22L, 25L),
            SeedStudent("stu_104", "Meera Iyer", "104", "10-A", "+91 99100 77341", 3L, 92L, 23L, 25L),
            SeedStudent("stu_105", "Kabir Mehta", "105", "9-A", "+91 98111 65432", 4L, 74L, 18L, 25L),
            SeedStudent("stu_106", "Ishaan Gupta", "106", "10-A", "+91 98450 88214", 5L, 95L, 24L, 25L)
        )

        demoStudents.forEach { s ->
            if (s.id !in existingStudentIds) {
                hasWrites = true
                val ref = studentsCol(uid).document(s.id)
                batch.set(
                    ref,
                    mapOf(
                        "userId" to uid,
                        "name" to s.name,
                        "roll" to s.roll,
                        "classSection" to s.classSection,
                        "parentPhone" to s.phone,
                        "avatarColorIndex" to s.colorIdx,
                        "attendanceRate" to s.rate,
                        "presentDays" to s.presentDays,
                        "totalDays" to s.totalDays,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
        }

        val today = todayIsoDate()
        val recentWeekdays = getRecentWeekdays(5)
        val weekdayStatuses = listOf(
            mapOf("stu_101" to "PRESENT", "stu_102" to "PRESENT", "stu_104" to "ABSENT", "stu_106" to "PRESENT"),
            mapOf("stu_101" to "PRESENT", "stu_102" to "PRESENT", "stu_104" to "PRESENT", "stu_106" to "PRESENT"),
            mapOf("stu_101" to "PRESENT", "stu_102" to "PRESENT", "stu_104" to "PRESENT", "stu_106" to "LATE"),
            mapOf("stu_101" to "PRESENT", "stu_102" to "PRESENT", "stu_104" to "ABSENT", "stu_106" to "PRESENT"),
            mapOf("stu_101" to "PRESENT", "stu_102" to "PRESENT", "stu_104" to "PRESENT", "stu_106" to "PRESENT")
        )

        recentWeekdays.forEachIndexed { idx, isoDate ->
            val recId = recordDocumentId("10-A", isoDate)
            if (recId !in existingRecordIds) {
                hasWrites = true
                val statuses = weekdayStatuses.getOrElse(idx) { weekdayStatuses.last() }
                val counts = countStatuses(statuses)
                batch.set(
                    recordsCol(uid).document(recId),
                    mapOf(
                        "userId" to uid,
                        "date" to isoDate,
                        "classSection" to "10-A",
                        "statuses" to statuses,
                        "presentCount" to counts.present,
                        "absentCount" to counts.absent,
                        "lateCount" to counts.late,
                        "leaveCount" to counts.leave,
                        "totalCount" to counts.total,
                        "revisionCount" to 1L,
                        "locked" to true,
                        "lastEditedBy" to editorName.take(100),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
        }

        val rec10BId = recordDocumentId("10-B", today)
        if (rec10BId !in existingRecordIds) {
            hasWrites = true
            batch.set(
                recordsCol(uid).document(rec10BId),
                mapOf(
                    "userId" to uid,
                    "date" to today,
                    "classSection" to "10-B",
                    "statuses" to mapOf("stu_103" to "PRESENT"),
                    "presentCount" to 1L,
                    "absentCount" to 0L,
                    "lateCount" to 0L,
                    "leaveCount" to 0L,
                    "totalCount" to 1L,
                    "revisionCount" to 1L,
                    "locked" to true,
                    "lastEditedBy" to editorName.take(100),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }

        val rec9AId = recordDocumentId("9-A", today)
        if (rec9AId !in existingRecordIds) {
            hasWrites = true
            batch.set(
                recordsCol(uid).document(rec9AId),
                mapOf(
                    "userId" to uid,
                    "date" to today,
                    "classSection" to "9-A",
                    "statuses" to mapOf("stu_105" to "ABSENT"),
                    "presentCount" to 0L,
                    "absentCount" to 1L,
                    "lateCount" to 0L,
                    "leaveCount" to 0L,
                    "totalCount" to 1L,
                    "revisionCount" to 1L,
                    "locked" to true,
                    "lastEditedBy" to editorName.take(100),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }

        val logs = listOf(
            SeedLog(
                "log_seed_saved",
                AuditCategory.ATTENDANCE,
                "Grade 10-A Attendance Saved",
                "3 present, 1 absent • Morning Roll Call",
                "10-A",
                false
            ),
            SeedLog(
                "log_seed_alert",
                AuditCategory.ALERT,
                "Low Attendance Alert",
                "Kabir Mehta (Roll #105) fell below 75% (74%)",
                "9-A",
                false
            ),
            SeedLog(
                "log_seed_enroll",
                AuditCategory.ENROLLMENT,
                "New Student Enrolled",
                "Meera Iyer added to Grade 10-A",
                "10-A",
                false
            )
        )

        logs.forEach { log ->
            if (log.id !in existingLogIds) {
                hasWrites = true
                batch.set(
                    auditLogsCol(uid).document(log.id),
                    mapOf(
                        "userId" to uid,
                        "category" to log.category.name,
                        "title" to log.title,
                        "description" to log.description,
                        "classSection" to log.classSection,
                        "readFlag" to log.readFlag,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
        }

        if (hasWrites) {
            batch.commit().await()
        }
    }

    suspend fun updateProfile(
        userId: String,
        displayName: String,
        schoolName: String,
        workspaceMode: WorkspaceMode,
        assignedClass: String
    ): Result<Unit> = runMutation(OperationType.UPDATE, "users/$userId") {
        val uid = requireMatchingUid(userId)
        val cleanName = displayName.trim()
        val cleanSchool = schoolName.trim()
        require(cleanName.length in 1..100) { "Display name must be between 1 and 100 characters." }
        require(cleanSchool.length in 1..100) { "School name must be between 1 and 100 characters." }
        userDoc(uid).update(
            mapOf(
                "displayName" to cleanName,
                "schoolName" to cleanSchool,
                "workspaceMode" to workspaceMode.name,
                "assignedClass" to assignedClass.trim().ifBlank { "10-A" }.take(30),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun updateWorkspaceMode(
        userId: String,
        mode: WorkspaceMode
    ): Result<Unit> = runMutation(OperationType.UPDATE, "users/$userId") {
        val uid = requireMatchingUid(userId)
        userDoc(uid).update(
            mapOf(
                "workspaceMode" to mode.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun addStudent(
        userId: String,
        name: String,
        roll: String,
        classSection: String,
        parentPhone: String,
        parentName: String? = null
    ): Result<Unit> = runMutation(OperationType.CREATE, "users/$userId/students") {
        val uid = requireMatchingUid(userId)
        val cleanName = name.trim()
        val cleanRoll = roll.trim()
        val cleanClass = classSection.trim()
        val cleanPhone = parentPhone.trim().take(30)
        require(cleanName.length in 1..100) { "Student name is required (max 100 chars)." }
        require(cleanRoll.length in 1..20) { "Roll number is required (max 20 chars)." }
        require(cleanClass.length in 1..30) { "Class & Section is required." }

        val colorIndex = (kotlin.math.abs(cleanName.hashCode()) % 6).toLong()
        val docRef = studentsCol(uid).document()
        val payload = mapOf(
            "userId" to uid,
            "name" to cleanName,
            "roll" to cleanRoll,
            "classSection" to cleanClass,
            "parentPhone" to cleanPhone,
            "parentName" to parentName?.trim()?.takeIf { it.isNotEmpty() }?.take(100),
            "avatarColorIndex" to colorIndex,
            "attendanceRate" to 100L,
            "presentDays" to 0L,
            "totalDays" to 0L,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }

        val logRef = auditLogsCol(uid).document()
        val batch = db.batch()
        batch.set(docRef, payload)
        batch.set(
            logRef,
            mapOf(
                "userId" to uid,
                "category" to AuditCategory.ENROLLMENT.name,
                "title" to "New Student Enrolled",
                "description" to "$cleanName (Roll #$cleanRoll) added to Grade $cleanClass".take(300),
                "classSection" to cleanClass,
                "readFlag" to false,
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
    }

    suspend fun updateStudent(
        userId: String,
        studentId: String,
        name: String,
        roll: String,
        classSection: String,
        parentPhone: String,
        parentName: String? = null
    ): Result<Unit> = runMutation(OperationType.UPDATE, "users/$userId/students/$studentId") {
        val uid = requireMatchingUid(userId)
        require(studentId.isNotBlank()) { "Student ID is required." }
        val cleanName = name.trim()
        val cleanRoll = roll.trim()
        val cleanClass = classSection.trim()
        val cleanPhone = parentPhone.trim().take(30)
        require(cleanName.length in 1..100) { "Student name is required." }
        require(cleanRoll.length in 1..20) { "Roll number is required." }
        require(cleanClass.length in 1..30) { "Class & Section is required." }

        val updates = mutableMapOf<String, Any>(
            "name" to cleanName,
            "roll" to cleanRoll,
            "classSection" to cleanClass,
            "parentPhone" to cleanPhone,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val cleanParent = parentName?.trim()?.take(100)
        if (!cleanParent.isNullOrEmpty()) {
            updates["parentName"] = cleanParent
        }
        studentsCol(uid).document(studentId).update(updates).await()
    }

    suspend fun deleteStudent(
        userId: String,
        studentId: String
    ): Result<Unit> = runMutation(OperationType.DELETE, "users/$userId/students/$studentId") {
        val uid = requireMatchingUid(userId)
        require(studentId.isNotBlank()) { "Student ID is required." }
        studentsCol(uid).document(studentId).delete().await()
    }

    suspend fun saveAttendance(
        userId: String,
        dateIso: String,
        classSection: String,
        statuses: Map<String, AttendanceStatus>,
        studentsInClass: List<Student>,
        editorName: String,
        existingRecord: AttendanceRecord?
    ): Result<Long> = runMutationWithValue(
        OperationType.WRITE,
        "users/$userId/attendance_records/${recordDocumentId(classSection, dateIso)}"
    ) {
        val uid = requireMatchingUid(userId)
        require(dateIso.matches(Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$"))) { "Date must be YYYY-MM-DD." }
        require(classSection.length in 1..30) { "Class section is invalid." }

        val recId = recordDocumentId(classSection, dateIso)
        val statusStrings = statuses.entries.take(200).associate { (k, v) -> k to v.name }
        val counts = countStatuses(statusStrings)
        val cleanEditor = editorName.trim().ifBlank { "Teacher" }.take(100)
        val nextRevision = (existingRecord?.revisionCount ?: 0L) + 1L

        val docRef = recordsCol(uid).document(recId)
        val batch = db.batch()

        if (existingRecord == null) {
            batch.set(
                docRef,
                mapOf(
                    "userId" to uid,
                    "date" to dateIso,
                    "classSection" to classSection,
                    "statuses" to statusStrings,
                    "presentCount" to counts.present,
                    "absentCount" to counts.absent,
                    "lateCount" to counts.late,
                    "leaveCount" to counts.leave,
                    "totalCount" to counts.total,
                    "revisionCount" to 1L,
                    "locked" to true,
                    "lastEditedBy" to cleanEditor,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        } else {
            batch.update(
                docRef,
                mapOf(
                    "statuses" to statusStrings,
                    "presentCount" to counts.present,
                    "absentCount" to counts.absent,
                    "lateCount" to counts.late,
                    "leaveCount" to counts.leave,
                    "totalCount" to counts.total,
                    "revisionCount" to nextRevision.coerceAtMost(1000L),
                    "locked" to true,
                    "lastEditedBy" to cleanEditor,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }

        // Update each student's attendance rate incrementally
        studentsInClass.forEach { student ->
            val newStatus = statuses[student.id] ?: return@forEach
            val oldStatus = existingRecord?.statuses?.get(student.id)?.let { AttendanceStatus.fromRaw(it) }
            val newPresentVal = if (newStatus == AttendanceStatus.PRESENT || newStatus == AttendanceStatus.LATE) 1L else 0L
            val oldPresentVal = if (oldStatus != null && (oldStatus == AttendanceStatus.PRESENT || oldStatus == AttendanceStatus.LATE)) 1L else 0L

            val updatedTotal = if (oldStatus == null) student.totalDays + 1L else student.totalDays.coerceAtLeast(1L)
            val updatedPresent = (student.presentDays + newPresentVal - oldPresentVal).coerceIn(0L, updatedTotal)
            val updatedRate = if (updatedTotal > 0L) ((updatedPresent * 100L) / updatedTotal).coerceIn(0L, 100L) else 100L

            batch.update(
                studentsCol(uid).document(student.id),
                mapOf(
                    "presentDays" to updatedPresent,
                    "totalDays" to updatedTotal,
                    "attendanceRate" to updatedRate,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }

        val timeFormatted = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
        val isEdit = existingRecord != null
        val logTitle = if (isEdit) {
            "Grade $classSection Attendance Updated (Rev #$nextRevision)"
        } else {
            "Grade $classSection Attendance Saved"
        }
        val logDesc = "${counts.present} present, ${counts.absent} absent, ${counts.late} late • $dateIso at $timeFormatted"

        batch.set(
            auditLogsCol(uid).document(),
            mapOf(
                "userId" to uid,
                "category" to if (isEdit) AuditCategory.EDIT.name else AuditCategory.ATTENDANCE.name,
                "title" to logTitle.take(120),
                "description" to logDesc.take(300),
                "classSection" to classSection,
                "readFlag" to false,
                "createdAt" to FieldValue.serverTimestamp()
            )
        )

        batch.commit().await()
        nextRevision
    }

    suspend fun markLogRead(userId: String, logId: String): Result<Unit> =
        runMutation(OperationType.UPDATE, "users/$userId/audit_logs/$logId") {
            val uid = requireMatchingUid(userId)
            auditLogsCol(uid).document(logId).update("readFlag", true).await()
        }

    suspend fun markAllLogsRead(userId: String, unreadIds: List<String>): Result<Unit> =
        runMutation(OperationType.UPDATE, "users/$userId/audit_logs") {
            val uid = requireMatchingUid(userId)
            if (unreadIds.isEmpty()) return@runMutation
            val batch = db.batch()
            unreadIds.take(400).forEach { id ->
                batch.update(auditLogsCol(uid).document(id), "readFlag", true)
            }
            batch.commit().await()
        }

    suspend fun logExportEvent(
        userId: String,
        formatLabel: String,
        periodLabel: String
    ): Result<Unit> = runMutation(OperationType.CREATE, "users/$userId/audit_logs") {
        val uid = requireMatchingUid(userId)
        auditLogsCol(uid).document().set(
            mapOf(
                "userId" to uid,
                "category" to AuditCategory.EXPORT.name,
                "title" to "$formatLabel Report Exported".take(120),
                "description" to "$periodLabel attendance summary generated & shared".take(300),
                "readFlag" to false,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    private suspend fun runMutation(
        op: OperationType,
        path: String,
        block: suspend () -> Unit
    ): Result<Unit> = try {
        block()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, op, path)
        Result.failure(e)
    }

    private suspend fun <T> runMutationWithValue(
        op: OperationType,
        path: String,
        block: suspend () -> T
    ): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, op, path)
        Result.failure(e)
    }

    private data class StatusCounts(
        val present: Long,
        val absent: Long,
        val late: Long,
        val leave: Long,
        val total: Long
    )

    private fun countStatuses(map: Map<String, String>): StatusCounts {
        var p = 0L
        var a = 0L
        var l = 0L
        var lv = 0L
        map.values.forEach { raw ->
            when (AttendanceStatus.fromRaw(raw)) {
                AttendanceStatus.PRESENT -> p++
                AttendanceStatus.ABSENT -> a++
                AttendanceStatus.LATE -> l++
                AttendanceStatus.LEAVE -> lv++
            }
        }
        return StatusCounts(p, a, l, lv, p + a + l + lv)
    }

    private data class SeedStudent(
        val id: String,
        val name: String,
        val roll: String,
        val classSection: String,
        val phone: String,
        val colorIdx: Long,
        val rate: Long,
        val presentDays: Long,
        val totalDays: Long
    )

    private data class SeedLog(
        val id: String,
        val category: AuditCategory,
        val title: String,
        val description: String,
        val classSection: String,
        val readFlag: Boolean
    )

    companion object {
        fun recordDocumentId(classSection: String, isoDate: String): String {
            val safeClass = classSection.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val safeDate = isoDate.replace(Regex("[^0-9-]"), "")
            return "${safeClass}_$safeDate"
        }

        fun todayIsoDate(): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        fun getRecentWeekdays(count: Int): List<String> {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val cal = Calendar.getInstance()
            val result = mutableListOf<String>()
            while (result.size < count) {
                val dow = cal.get(Calendar.DAY_OF_WEEK)
                if (dow != Calendar.SATURDAY && dow != Calendar.SUNDAY) {
                    result.add(0, fmt.format(cal.time))
                }
                cal.add(Calendar.DAY_OF_YEAR, -1)
            }
            return result
        }
    }
}
