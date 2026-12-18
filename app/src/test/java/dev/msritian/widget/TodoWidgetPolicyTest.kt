package dev.msritian.widget

import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.DEMO_PROFILE
import dev.msritian.data.EntrySource
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.data.courseKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TodoWidgetPolicyTest {
    private val accountA = "a".repeat(32)
    private val accountB = "b".repeat(32)
    private val today = LocalDate.of(2026, 12, 18)

    private fun portalProfile(account: String, semester: Int) = Profile(
        id = "portal-$account-$semester",
        name = "Synthetic Student PrivateName",
        semester = semester,
        section = "A",
        demo = false,
        branch = "CS",
    )

    private fun courseSnapshot(profileId: String, code: String) = CourseSnapshot(
        course = Course(
            id = courseKey(profileId, code),
            profileId = profileId,
            code = code,
            name = "Synthetic Course $code",
            type = CourseType.THEORY,
        ),
    )

    @Test
    fun optimisticCompletionRemovesOnlyMatchingItemOnce() {
        val item = TodoWidgetItem("task", "profile", "Review", null, "Today", false)
        val original = TodoWidgetSnapshot.Todo(listOf(item), 1, "profile")
        assertNull(original.withoutItem("other", item.id))
        val next = requireNotNull(original.withoutItem("profile", item.id))
        assertEquals(0, next.openCount)
        assertTrue(next.items.isEmpty())
        assertNull(next.withoutItem("profile", item.id))
    }

    @Test
    fun lockAndSignOutHideAllTodos() {
        val profile = portalProfile(accountA, 4)
        val plans = listOf(
            PlanItem(profile.id, "p1", PlanKind.DEADLINE, "Secret task", today.toString()),
        )

        val locked = buildTodoWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = true,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = emptyList(),
            plans = plans,
            today = today,
        )
        assertEquals(TodoWidgetSnapshot.DeviceLocked, locked)

        val signedOut = buildTodoWidgetSnapshot(
            accountId = null,
            accountLockedOrError = false,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = emptyList(),
            plans = plans,
            today = today,
        )
        assertEquals(TodoWidgetSnapshot.SignedOut, signedOut)
    }

    @Test
    fun scopesProfileExcludesPortalAndCompletedAndJoinsCourseCode() {
        val sem3 = portalProfile(accountA, 3)
        val sem4 = portalProfile(accountA, 4)
        val foreign = portalProfile(accountB, 5)
        val demo = Profile(DEMO_PROFILE, "Demo", 6, demo = true)

        val cs301 = courseSnapshot(sem4.id, "CS301")
        val foreignCourse = courseSnapshot(foreign.id, "CS501")

        val plans = listOf(
            // Belongs to active sem4 -> included
            PlanItem(
                profileId = sem4.id,
                id = "open-1",
                kind = PlanKind.DEADLINE,
                title = "DBMS ER Diagram Quiz Prep",
                date = today.toString(),
                minute = 17 * 60,
                courseId = cs301.course.id,
                completed = false,
                source = EntrySource.MANUAL,
            ),
            // Completed -> excluded
            PlanItem(
                profileId = sem4.id,
                id = "done-1",
                kind = PlanKind.DEADLINE,
                title = "Already finished",
                date = today.toString(),
                completed = true,
                source = EntrySource.MANUAL,
            ),
            // Portal -> excluded
            PlanItem(
                profileId = sem4.id,
                id = "portal-1",
                kind = PlanKind.HOLIDAY,
                title = "Portal holiday",
                date = today.toString(),
                completed = false,
                source = EntrySource.PORTAL,
            ),
            // Different semester -> excluded when sem4 is active
            PlanItem(
                profileId = sem3.id,
                id = "sem3-1",
                kind = PlanKind.STUDY,
                title = "Old semester task",
                date = today.toString(),
            ),
            // Foreign account -> excluded
            PlanItem(
                profileId = foreign.id,
                id = "foreign-1",
                kind = PlanKind.DEADLINE,
                title = "Foreign task",
                date = today.toString(),
                courseId = foreignCourse.course.id,
            ),
            // Demo profile -> excluded
            PlanItem(
                profileId = demo.id,
                id = "demo-1",
                kind = PlanKind.DEADLINE,
                title = "Demo task",
                date = today.toString(),
            ),
            // Open item with foreign courseId -> title included, foreign course code must NOT leak
            PlanItem(
                profileId = sem4.id,
                id = "open-2",
                kind = PlanKind.REMINDER,
                title = "Return library books",
                date = today.plusDays(1).toString(),
                courseId = foreignCourse.course.id,
            ),
        )

        val snapshot = buildTodoWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            profiles = listOf(demo, foreign, sem3, sem4),
            selectedProfileId = foreign.id, // foreign selection must fall back to accountA's highest sem (sem4)
            courses = listOf(cs301, foreignCourse),
            plans = plans,
            today = today,
        ) as TodoWidgetSnapshot.Todo

        assertEquals(sem4.id, snapshot.profileId)
        assertEquals(2, snapshot.openCount)
        assertEquals(listOf("open-1", "open-2"), snapshot.items.map { it.id })
        assertEquals("CS301", snapshot.items[0].courseCode)
        assertEquals("Today, 5:00 PM", snapshot.items[0].dateText)
        assertEquals("CS301 · Today, 5:00 PM", formatTodoItemSubtitle(snapshot.items[0]))
        assertNull(snapshot.items[1].courseCode)
        assertEquals("Tomorrow", formatTodoItemSubtitle(snapshot.items[1]))
        assertEquals("2 open", formatTodoCountLabel(snapshot.openCount))
    }

    @Test
    fun ordersByDateMinuteNullsFirstTitleAndId() {
        val profile = portalProfile(accountA, 4)
        val plans = listOf(
            PlanItem(profile.id, "id-b", PlanKind.REMINDER, "Alpha", today.toString(), minute = 540),
            PlanItem(profile.id, "id-a", PlanKind.REMINDER, "Alpha", today.toString(), minute = 540),
            PlanItem(profile.id, "id-z", PlanKind.REMINDER, "Beta", today.toString(), minute = 540),
            PlanItem(profile.id, "id-untimed", PlanKind.REMINDER, "Untimed today", today.toString(), minute = null),
            PlanItem(profile.id, "id-tomorrow", PlanKind.REMINDER, "Tomorrow item", today.plusDays(1).toString(), minute = 480),
            PlanItem(profile.id, "id-yesterday", PlanKind.DEADLINE, "Yesterday item", today.minusDays(1).toString(), minute = 600),
        )

        val snapshot = buildTodoWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = emptyList(),
            plans = plans,
            today = today,
        ) as TodoWidgetSnapshot.Todo

        assertEquals(
            listOf("id-yesterday", "id-untimed", "id-a", "id-b", "id-z", "id-tomorrow"),
            snapshot.items.map { it.id },
        )
    }

    @Test
    fun overdueAppliesOnlyToPastDueDeadlineAndStudyItems() {
        val profile = portalProfile(accountA, 4)
        val cs301 = courseSnapshot(profile.id, "CS301")
        val yesterday = today.minusDays(1).toString()
        val plans = listOf(
            PlanItem(profile.id, "d-past", PlanKind.DEADLINE, "Lab Record", yesterday, courseId = cs301.course.id),
            PlanItem(profile.id, "s-past", PlanKind.STUDY, "Revise Unit 3", yesterday, minute = 17 * 60),
            PlanItem(profile.id, "e-past", PlanKind.EXAM, "Past Exam", yesterday),
            PlanItem(profile.id, "r-past", PlanKind.REMINDER, "Past Reminder", yesterday),
            PlanItem(profile.id, "h-past", PlanKind.HOLIDAY, "Past Holiday", yesterday),
            PlanItem(profile.id, "d-today", PlanKind.DEADLINE, "Due Today", today.toString()),
        )

        val snapshot = buildTodoWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = listOf(cs301),
            plans = plans,
            today = today,
        ) as TodoWidgetSnapshot.Todo

        val byId = snapshot.items.associateBy { it.id }
        assertTrue(byId.getValue("d-past").isOverdue)
        assertTrue(byId.getValue("s-past").isOverdue)
        assertFalse(byId.getValue("e-past").isOverdue)
        assertFalse(byId.getValue("r-past").isOverdue)
        assertFalse(byId.getValue("h-past").isOverdue)
        assertFalse(byId.getValue("d-today").isOverdue)

        assertEquals("Overdue · CS301 · Yesterday", formatTodoItemSubtitle(byId.getValue("d-past")))
        assertEquals("Overdue · Yesterday, 5:00 PM", formatTodoItemSubtitle(byId.getValue("s-past")))
    }

    @Test
    fun capsDisplayedItemsAtThirtyWhilePreservingOpenCount() {
        val profile = portalProfile(accountA, 4)
        val plans = (1..35).map { index ->
            PlanItem(
                profileId = profile.id,
                id = "p-${index.toString().padStart(2, '0')}",
                kind = PlanKind.DEADLINE,
                title = "Task $index",
                date = today.plusDays(index.toLong()).toString(),
            )
        }

        val snapshot = buildTodoWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            profiles = listOf(profile),
            selectedProfileId = profile.id,
            courses = emptyList(),
            plans = plans,
            today = today,
        ) as TodoWidgetSnapshot.Todo

        assertEquals(35, snapshot.openCount)
        assertEquals(30, snapshot.items.size)
        assertEquals("p-01", snapshot.items.first().id)
        assertEquals("p-30", snapshot.items.last().id)
        assertEquals("35 open", formatTodoCountLabel(snapshot.openCount))
    }

    @Test
    fun emptySyncedAccountShowsAllClearAndEmptyItems() {
        val snapshot = buildTodoWidgetSnapshot(
            accountId = accountA,
            accountLockedOrError = false,
            profiles = emptyList(),
            selectedProfileId = null,
            courses = emptyList(),
            plans = emptyList(),
            today = today,
        ) as TodoWidgetSnapshot.Todo

        assertTrue(snapshot.items.isEmpty())
        assertEquals(0, snapshot.openCount)
        assertNull(snapshot.profileId)
        assertEquals("All clear", formatTodoCountLabel(snapshot.openCount))
    }
}
