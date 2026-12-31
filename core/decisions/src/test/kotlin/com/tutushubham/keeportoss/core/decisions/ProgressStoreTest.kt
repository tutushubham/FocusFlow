package com.tutushubham.keeportoss.core.decisions

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

// Robolectric sets an Android version, without which DataStore cannot replace its file on Windows.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class ProgressStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "deck.preferences_pb") }

    @Test
    fun progressSurvivesARestartAndIsDroppedWhenMediaStoreIsRebuilt() =
        runTest {
            val decisions = mapOf(1L to Decision.Keep, 2L to Decision.Toss)
            val first = Job()
            ProgressStore(PreferenceDataStoreFactory.create(scope = CoroutineScope(first + UnconfinedTestDispatcher())) { file })
                .save("camera", "v1", decisions)
            first.cancelAndJoin()

            val second = Job()
            val store =
                ProgressStore(PreferenceDataStoreFactory.create(scope = CoroutineScope(second + UnconfinedTestDispatcher())) { file })

            assertEquals(decisions, store.load("camera", "v1"))
            assertEquals(mapOf("camera" to setOf(1L, 2L)), store.all("v1").first().mapValues { it.value.keys })
            assertEquals(emptyMap<Long, Decision>(), store.load("camera", "v2"))
            store.save("camera", "v1", emptyMap())
            assertEquals(emptyMap<Long, Decision>(), store.load("camera", "v1"))
            second.cancelAndJoin()
        }

    @Test
    fun aDamagedFileStartsEmptyAndCanBeSavedToAgain() =
        runTest {
            file.writeText("not a preferences file")
            val store =
                ProgressStore.open(
                    CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)),
                ) { file }

            assertEquals(emptyMap<Long, Decision>(), store.load("camera", "v1"))
            store.save("camera", "v1", mapOf(1L to Decision.Toss))
            assertEquals(mapOf(1L to Decision.Toss), store.load("camera", "v1"))
        }

    @Test
    fun choicesFromAnotherGalleryVersionAreDroppedOnce() =
        runTest {
            val store =
                ProgressStore.open(CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))) {
                    file
                }
            store.save("camera", "old", mapOf(1L to Decision.Toss))
            store.save("other", "new", mapOf(2L to Decision.Keep))

            assertEquals(true, store.dropStale("new"))
            assertEquals(false, store.dropStale("new"))
            assertEquals(mapOf(2L to Decision.Keep), store.load("other", "new"))
        }
}
