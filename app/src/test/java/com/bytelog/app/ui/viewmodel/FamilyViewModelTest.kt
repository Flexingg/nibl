package com.bytelog.app.ui.viewmodel

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.cloud.Account
import com.bytelog.app.data.family.FamilyBackend
import com.bytelog.app.data.family.FamilyRepository
import com.bytelog.app.data.family.Share
import com.bytelog.app.data.family.ShareOutcome
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.NoFoodSearch
import com.bytelog.app.data.remote.UserMacroGoals
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.testing.NoAi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FamilyViewModelTest {
    private lateinit var db: ByteLogDatabase
    private lateinit var food: FoodRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ByteLogDatabase::class.java).allowMainThreadQueries().build()
        food = FoodRepository(db.foodDao(), db.foodEntryDao(), db.mealTypeDao(), NoAi, NoFoodSearch, SettingsRepository(context), CoroutineScope(SupervisorJob() + Dispatchers.IO))
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun waitFor(timeoutMs: Long = 10_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            ShadowLooper.idleMainLooper()
            check(System.currentTimeMillis() < end) { "Timed out waiting" }
            Thread.sleep(20)
        }
    }

    @Test
    fun relationshipsAreAccountScopedAndAmbiguityDoesNotPickSomeone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var account = "alice"
        val prefs = context.getSharedPreferences("test_relations", Context.MODE_PRIVATE)
        val relations = com.bytelog.app.data.family.Relations(prefs) { account }
        relations.set("sam", "My Wife")
        assertEquals("Wife", relations.get("sam"))
        account = "bob"
        assertEquals("", relations.get("sam"))
        val first = FamilyMember("a", "Alex", null, emptyMap(), relation = "daughter")
        val other = first.copy(userId = "b", name = "Sam")
        assertTrue(runCatching { com.bytelog.app.data.family.resolveMember(listOf(first, other), "my daughter") }.isFailure)
        assertEquals(first, com.bytelog.app.data.family.resolveMember(listOf(first), "My Daughter"))
    }

    @Test
    fun reloadsAutomaticallyWhenAccountRestoresAndClearsOnSignOut() {
        val today = LocalDate.now().toString()
        val kathy = FamilyMember("kathy", "Kathy Randall", null, mapOf("can_manage_diary" to true, "can_view_reports" to true, "is_family" to true))
        val accountFlow = MutableStateFlow<Account?>(null)
        val backend = object : FamilyBackend {
            override val howToJoin = "Join"
            override suspend fun members(): Result<List<FamilyMember>> =
                if (accountFlow.value == null) Result.failure(IllegalStateException("Sign in to your Cor925 account (Settings) to use Friends & Family"))
                else Result.success(listOf(kathy))
            override suspend fun entries(member: FamilyMember, date: String): Result<List<FoodEntry>> =
                Result.success(listOf(FoodEntry("e1", foodName = "Dinner Bowl", mealTypeId = "dinner", mealName = "Dinner", quantity = 1f, unit = "bowl", calories = 650f, protein = 40f, carbs = 50f, fat = 20f, entryDate = today)))
            override suspend fun goals(member: FamilyMember, date: String): Result<UserMacroGoals?> =
                Result.success(UserMacroGoals(2100f, 150f, 200f, 70f))
            override suspend fun sendMeal(entries: List<FoodEntry>, shares: List<Share>): List<ShareOutcome> = emptyList()
        }

        val vm = FamilyViewModel(FamilyRepository(backend, food), accountFlow)
        waitFor { !vm.state.value.loading && vm.state.value.error != null }
        assertTrue(vm.state.value.members.isEmpty())
        assertNotNull(vm.state.value.error)

        // Firebase Auth finishes restoring the signed-in user: FamilyViewModel must load without manual refresh.
        accountFlow.value = Account("me", "Joe", "joe@example.com", null)
        waitFor { !vm.state.value.loading && vm.state.value.members.size == 1 && vm.state.value.today.size == 1 }
        assertNull(vm.state.value.error)
        assertEquals("Kathy Randall", vm.state.value.members.single().displayName)
        assertEquals(650f, vm.state.value.today["kathy"]!!.calories, 0.01f)

        // Sign out clears cached members and today numbers.
        accountFlow.value = null
        waitFor { vm.state.value.members.isEmpty() && vm.state.value.today.isEmpty() }
        assertTrue(vm.state.value.members.isEmpty())
        assertTrue(vm.state.value.today.isEmpty())
    }
}
