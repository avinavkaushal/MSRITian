package dev.msritian.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SectionSwitchTest {
    @Test
    fun academicsSwitchUpdatesImmediatelyWhenScrollSuspendsAndCancelsOnBackToOriginal() = runBlocking {
        withTimeout(5_000) {
            val scope = CoroutineScope(coroutineContext + SupervisorJob())
            try {
                val reset = SectionScrollReset(scope)
                var section = AcademicsSection.COURSES
                val marksGate = CompletableDeferred<Unit>()
                val coursesGate = CompletableDeferred<Unit>()
                var marksCancelled = false
                var coursesCompleted = false

                // Simulate A -> B where B's scrollTo(0) suspends on mutex contention.
                assertTrue(
                    switchSection(
                        current = section,
                        next = AcademicsSection.MARKS,
                        update = { section = it },
                        resetScroll = reset,
                        scrollToTop = {
                            try {
                                marksGate.await()
                            } catch (cancelled: CancellationException) {
                                marksCancelled = true
                                throw cancelled
                            }
                        },
                    ),
                )
                assertEquals(AcademicsSection.MARKS, section)

                // Rapid back-to-original B -> A must win immediately and cancel B's pending reset.
                assertTrue(
                    switchSection(
                        current = section,
                        next = AcademicsSection.COURSES,
                        update = { section = it },
                        resetScroll = reset,
                        scrollToTop = {
                            coursesGate.await()
                            coursesCompleted = true
                        },
                    ),
                )
                assertEquals(AcademicsSection.COURSES, section)
                yield()
                assertTrue(marksCancelled)

                marksGate.complete(Unit)
                coursesGate.complete(Unit)
                yield()
                assertEquals(AcademicsSection.COURSES, section)
                assertTrue(coursesCompleted)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun academicsRapidThreeWaySwitchKeepsLatestSectionAndCancelsSupersededReset() = runBlocking {
        withTimeout(5_000) {
            val scope = CoroutineScope(coroutineContext + SupervisorJob())
            try {
                val reset = SectionScrollReset(scope)
                var section = AcademicsSection.COURSES
                val marksGate = CompletableDeferred<Unit>()
                var marksCancelled = false
                var resourcesResetCount = 0

                switchSection(
                    current = section,
                    next = AcademicsSection.MARKS,
                    update = { section = it },
                    resetScroll = reset,
                    scrollToTop = {
                        try {
                            marksGate.await()
                        } catch (cancelled: CancellationException) {
                            marksCancelled = true
                            throw cancelled
                        }
                    },
                )
                switchSection(
                    current = section,
                    next = AcademicsSection.RESOURCES,
                    update = { section = it },
                    resetScroll = reset,
                    scrollToTop = { resourcesResetCount++ },
                )

                assertEquals(AcademicsSection.RESOURCES, section)
                yield()
                assertTrue(marksCancelled)
                assertEquals(1, resourcesResetCount)

                marksGate.complete(Unit)
                yield()
                assertEquals(AcademicsSection.RESOURCES, section)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun academicsSwitchSurvivesUserInputCancellation() = runBlocking {
        withTimeout(5_000) {
            val scope = CoroutineScope(coroutineContext + SupervisorJob())
            try {
                val reset = SectionScrollReset(scope)
                var section = AcademicsSection.COURSES
                var attempts = 0

                assertTrue(
                    switchSection(
                        current = section,
                        next = AcademicsSection.MARKS,
                        update = { section = it },
                        resetScroll = reset,
                        scrollToTop = {
                            attempts++
                            throw CancellationException("Mutation interrupted")
                        },
                    ),
                )
                assertEquals(AcademicsSection.MARKS, section)
                assertEquals(1, attempts)

                assertTrue(
                    switchSection(
                        current = section,
                        next = AcademicsSection.RESOURCES,
                        update = { section = it },
                        resetScroll = reset,
                        scrollToTop = {
                            attempts++
                            throw CancellationException("Mutation interrupted")
                        },
                    ),
                )
                assertEquals(AcademicsSection.RESOURCES, section)
                assertEquals(2, attempts)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun plannerSwitchPreservesArchivePreemptionAndSkipsResetForArchive() = runBlocking {
        withTimeout(5_000) {
            val scope = CoroutineScope(coroutineContext + SupervisorJob())
            try {
                val reset = SectionScrollReset(scope)
                var view = PlannerView.AGENDA
                val weekGate = CompletableDeferred<Unit>()
                var weekCancelled = false
                var resetCalls = 0
                val shouldReset: (PlannerView, PlannerView) -> Boolean = { from, to ->
                    from != PlannerView.ARCHIVE && to != PlannerView.ARCHIVE
                }

                // AGENDA -> WEEK suspends on shared plannerScroll.
                assertTrue(
                    switchSection(
                        current = view,
                        next = PlannerView.WEEK,
                        update = { view = it },
                        resetScroll = reset,
                        shouldReset = shouldReset,
                        scrollToTop = {
                            resetCalls++
                            try {
                                weekGate.await()
                            } catch (cancelled: CancellationException) {
                                weekCancelled = true
                                throw cancelled
                            }
                        },
                    ),
                )
                assertEquals(PlannerView.WEEK, view)
                assertEquals(1, resetCalls)

                // Switching into Archive skips reset-to-top and cancels the pending WEEK reset.
                assertTrue(
                    switchSection(
                        current = view,
                        next = PlannerView.ARCHIVE,
                        update = { view = it },
                        resetScroll = reset,
                        shouldReset = shouldReset,
                        scrollToTop = { resetCalls++ },
                    ),
                )
                assertEquals(PlannerView.ARCHIVE, view)
                yield()
                assertTrue(weekCancelled)
                assertEquals(1, resetCalls)

                // Returning from Archive also preserves saved scroll position.
                assertTrue(
                    switchSection(
                        current = view,
                        next = PlannerView.AGENDA,
                        update = { view = it },
                        resetScroll = reset,
                        shouldReset = shouldReset,
                        scrollToTop = { resetCalls++ },
                    ),
                )
                assertEquals(PlannerView.AGENDA, view)
                assertEquals(1, resetCalls)

                // AGENDA -> WEEK still succeeds if UserInput cancels scrollTo(0).
                assertTrue(
                    switchSection(
                        current = view,
                        next = PlannerView.WEEK,
                        update = { view = it },
                        resetScroll = reset,
                        shouldReset = shouldReset,
                        scrollToTop = {
                            resetCalls++
                            throw CancellationException("Mutation interrupted")
                        },
                    ),
                )
                assertEquals(PlannerView.WEEK, view)
                assertEquals(2, resetCalls)

                weekGate.complete(Unit)
                assertEquals(PlannerView.WEEK, view)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun settingsOpenUpdatesImmediatelyAndTabLeaveCancelsPendingReset() = runBlocking {
        withTimeout(5_000) {
            val scope = CoroutineScope(coroutineContext + SupervisorJob())
            try {
                val reset = SectionScrollReset(scope)
                var settingsOpen = false
                val gate = CompletableDeferred<Unit>()
                var cancelled = false
                var attempts = 0

                assertTrue(
                    switchSection(
                        current = settingsOpen,
                        next = true,
                        update = { settingsOpen = it },
                        resetScroll = reset,
                        scrollToTop = {
                            attempts++
                            try {
                                gate.await()
                            } catch (e: CancellationException) {
                                cancelled = true
                                throw e
                            }
                        },
                    ),
                )
                assertTrue(settingsOpen)
                assertEquals(1, attempts)

                // Repeated open while already open is a no-op and preserves the active reset.
                assertFalse(
                    switchSection(
                        current = settingsOpen,
                        next = true,
                        update = { settingsOpen = it },
                        resetScroll = reset,
                        scrollToTop = { attempts++ },
                    ),
                )
                assertEquals(1, attempts)
                assertFalse(cancelled)

                // Leaving Profile cancels the pending scroll reset.
                reset.cancel()
                yield()
                assertTrue(cancelled)
                gate.complete(Unit)

                // Reopening under UserInput cancellation still opens Settings.
                settingsOpen = false
                assertTrue(
                    switchSection(
                        current = settingsOpen,
                        next = true,
                        update = { settingsOpen = it },
                        resetScroll = reset,
                        scrollToTop = {
                            attempts++
                            throw CancellationException("Mutation interrupted")
                        },
                    ),
                )
                assertTrue(settingsOpen)
                assertEquals(2, attempts)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun reentrantSwitchInsideScrollToCancelsOuterSuspendedReset(): Unit = runBlocking {
        withTimeout(5_000) {
            val scope = CoroutineScope(coroutineContext + SupervisorJob())
            try {
                val reset = SectionScrollReset(scope)
                var section = AcademicsSection.COURSES
                val outerGate = CompletableDeferred<Unit>()
                var outerCancelled = false
                var innerResetRan = false

                switchSection(
                    current = section,
                    next = AcademicsSection.MARKS,
                    update = { section = it },
                    resetScroll = reset,
                    scrollToTop = {
                        switchSection(
                            current = section,
                            next = AcademicsSection.COURSES,
                            update = { section = it },
                            resetScroll = reset,
                            scrollToTop = { innerResetRan = true },
                        )
                        try {
                            outerGate.await()
                        } catch (e: CancellationException) {
                            outerCancelled = true
                            throw e
                        }
                    },
                )

                assertEquals(AcademicsSection.COURSES, section)
                assertTrue(innerResetRan)
                yield()
                assertTrue(outerCancelled)
                outerGate.complete(Unit)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun sameSectionSwitchIsNoOpAndDoesNotCancelPendingReset() = runBlocking {
        withTimeout(5_000) {
            val scope = CoroutineScope(coroutineContext + SupervisorJob())
            try {
                val reset = SectionScrollReset(scope)
                val gate = CompletableDeferred<Unit>()
                var pendingCancelled = false
                var updates = 0
                var section = AcademicsSection.COURSES

                switchSection(
                    current = section,
                    next = AcademicsSection.MARKS,
                    update = {
                        updates++
                        section = it
                    },
                    resetScroll = reset,
                    scrollToTop = {
                        try {
                            gate.await()
                        } catch (e: CancellationException) {
                            pendingCancelled = true
                            throw e
                        }
                    },
                )
                assertEquals(1, updates)
                assertEquals(AcademicsSection.MARKS, section)

                assertFalse(
                    switchSection(
                        current = section,
                        next = AcademicsSection.MARKS,
                        update = {
                            updates++
                            section = it
                        },
                        resetScroll = reset,
                        scrollToTop = { updates += 100 },
                    ),
                )
                assertEquals(1, updates)
                assertFalse(pendingCancelled)

                gate.complete(Unit)
                yield()
                assertFalse(pendingCancelled)
            } finally {
                scope.cancel()
            }
        }
    }
}
