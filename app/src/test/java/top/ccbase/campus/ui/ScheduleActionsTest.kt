package top.ccbase.campus.ui
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.ui.schedule.ScheduleScreen
import top.ccbase.campus.ui.theme.CampusTheme
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class ScheduleActionsTest {
 @get:Rule val rule=createComposeRule()
 @Test fun `课表顶部不再有更新和编辑按钮`() {
  // 2026-12-29 用户：「把课表里更新课表和编辑课表的按钮删了」
  val ctx=ApplicationProvider.getApplicationContext<Context>()
  val db=Room.inMemoryDatabaseBuilder(ctx,CampusDb::class.java).allowMainThreadQueries().build()
  rule.setContent {CampusTheme {ScheduleScreen(db)}}
  rule.onNodeWithText("更新课表").assertDoesNotExist()
  rule.onNodeWithText("编辑课表").assertDoesNotExist()
  rule.onNodeWithText("刷新").assertDoesNotExist()
 }
}
