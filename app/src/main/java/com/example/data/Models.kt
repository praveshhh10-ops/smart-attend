package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class WorkspaceMode(val label: String) {
    TEACHER("Teacher"),
    ADMIN("Admin");

    companion object {
        fun fromRaw(raw: String?): WorkspaceMode =
            entries.firstOrNull { it.name == raw } ?: TEACHER
    }
}

enum class AttendanceStatus(val shortLabel: String, val displayLabel: String) {
    PRESENT("P", "Present"),
    ABSENT("A", "Absent"),
    LATE("L", "Late"),
    LEAVE("Lv", "On Leave");

    companion object {
        fun fromRaw(raw: String?): AttendanceStatus =
            entries.firstOrNull { it.name == raw } ?: PRESENT
    }
}

enum class AuditCategory {
    ATTENDANCE,
    ALERT,
    ENROLLMENT,
    EXPORT,
    EDIT;

    companion object {
        fun fromRaw(raw: String?): AuditCategory =
            entries.firstOrNull { it.name == raw } ?: ATTENDANCE
    }
}

enum class ReportPeriod(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly")
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    val userId: String = "",
    val displayName: String = "Priya Nair",
    val schoolName: String = "Oakridge High School",
    val workspaceMode: String = WorkspaceMode.TEACHER.name,
    val assignedClass: String = "10-A",
    val seeded: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedMode(): WorkspaceMode = WorkspaceMode.fromRaw(workspaceMode)
}

@Keep
@IgnoreExtraProperties
data class Student(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val roll: String = "",
    val classSection: String = "10-A",
    val parentPhone: String = "",
    val parentName: String? = null,
    val avatarColorIndex: Long = 0L,
    val attendanceRate: Long = 100L,
    val presentDays: Long = 0L,
    val totalDays: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AttendanceRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val date: String = "",
    val classSection: String = "10-A",
    val statuses: Map<String, String> = emptyMap(),
    val presentCount: Long = 0L,
    val absentCount: Long = 0L,
    val lateCount: Long = 0L,
    val leaveCount: Long = 0L,
    val totalCount: Long = 0L,
    val revisionCount: Long = 1L,
    val locked: Boolean = true,
    val lastEditedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = AuditCategory.ATTENDANCE.name,
    val title: String = "",
    val description: String = "",
    val classSection: String? = null,
    val readFlag: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun resolvedCategory(): AuditCategory = AuditCategory.fromRaw(category)
}

object SchoolClasses {
    val DEFAULT_CLASSES = listOf("10-A", "10-B", "9-A")

    fun displayName(code: String): String = when (code) {
        "10-A" -> "Grade 10 - A"
        "10-B" -> "Grade 10 - B"
        "9-A" -> "Grade 9 - A"
        else -> "Grade $code"
    }

    fun shortDisplayName(code: String): String = "Grade $code"
}
