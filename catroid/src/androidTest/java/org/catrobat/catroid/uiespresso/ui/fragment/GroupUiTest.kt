/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2026 The Catrobat Team
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.catrobat.catroid.uiespresso.ui.fragment

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.CoordinatesProvider
import androidx.test.espresso.action.GeneralLocation
import androidx.test.espresso.action.GeneralSwipeAction
import androidx.test.espresso.action.Press
import androidx.test.espresso.action.Swipe
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions.actionOnItemAtPosition
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.hasSibling
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.content.GroupHierarchy
import org.catrobat.catroid.content.GroupItemSprite
import org.catrobat.catroid.content.GroupSprite
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.test.utils.TestUtils
import org.catrobat.catroid.ui.ProjectActivity
import org.catrobat.catroid.ui.recyclerview.util.UniqueNameProvider
import org.catrobat.catroid.uiespresso.util.UiTestUtils
import org.catrobat.catroid.uiespresso.util.rules.FragmentActivityTestRule
import org.hamcrest.CoreMatchers.allOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject

/**
 * UI regression tests for the reported group/object-list bugs, executed on a
 * real Android emulator in CI:
 *  - a newly created object must appear in the list immediately,
 *  - dragging an object into a group must keep it visible inside the group,
 *  - the group eye toggle must hide/show descendants without deleting them.
 */
@RunWith(AndroidJUnit4::class)
class GroupUiTest {

    @get:Rule
    var baseActivityTestRule = FragmentActivityTestRule(
        ProjectActivity::class.java, ProjectActivity.EXTRA_FRAGMENT_POSITION,
        ProjectActivity.FRAGMENT_SPRITES
    )

    private val projectManager by inject(ProjectManager::class.java)
    private val createdProjects = mutableListOf<String>()

    @After
    fun tearDown() {
        createdProjects.forEach { TestUtils.deleteProjects(it) }
    }

    @Test
    fun newEmptySprite_appearsImmediatelyInObjectList() {
        val project = UiTestUtils.createDefaultTestProject("GroupUiNewSpriteTest")
        createdProjects.add(project.name)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val expectedName = UniqueNameProvider().getUniqueNameInNameables(
            context.getString(R.string.default_sprite_name),
            project.defaultScene.spriteList
        )
        baseActivityTestRule.launchActivity()

        onView(withId(R.id.button_add)).perform(click())
        onView(withId(R.id.dialog_new_look_empty_object)).perform(click())
        onView(withText(R.string.ok)).inRoot(isDialog()).perform(click())

        // Regression: the new object used to stay invisible until the user
        // left and re-entered this screen.
        onView(withText(expectedName)).check(matches(isDisplayed()))
        assertTrue(
            project.defaultScene.spriteList.any { it.name == expectedName }
        )
    }

    @Test
    fun dragSpriteIntoGroup_objectRemainsVisibleInsideGroup() {
        val project = createProjectWithGroup("GroupUiDragTest")
        baseActivityTestRule.launchActivity()

        onView(withText("DragMe")).check(matches(isDisplayed()))
        onView(withText("MyGroup")).check(matches(isDisplayed()))

        // Visible list: Background(0), DragMe(1), MyGroup(2). Long-press drag
        // DragMe down onto the group header, like a user would.
        onView(withId(R.id.recycler_view)).perform(
            actionOnItemAtPosition<RecyclerView.ViewHolder>(1, dragToPosition(2))
        )

        // Regression: the object used to disappear after being put into a group.
        onView(withText("DragMe")).check(matches(isDisplayed()))
        val scene = projectManager.currentlyEditedScene
        val moved = scene.spriteList.firstOrNull { it.name == "DragMe" }
        assertNotNull("DragMe must still exist in the scene", moved)
        val group = scene.spriteList.filterIsInstance<GroupSprite>()
            .first { it.name == "MyGroup" }
        assertTrue("DragMe must become a group item", moved is GroupItemSprite)
        assertEquals(GroupHierarchy.getGroupId(group), moved!!.parentGroupId)
        assertFalse("Group must be expanded after the drop", group.isCollapsed)
    }

    @Test
    fun groupEyeToggle_hidesAndShowsDescendantsWithoutDeletingThem() {
        val project = Project(
            ApplicationProvider.getApplicationContext(), "GroupUiEyeTest"
        )
        createdProjects.add(project.name)
        val group = GroupSprite("MyGroup")
        group.setCollapsed(false)
        project.defaultScene.addSprite(group)
        val dragMe = Sprite("DragMe")
        project.defaultScene.addSprite(dragMe)
        GroupHierarchy.reparent(project.defaultScene, dragMe, group)
        projectManager.currentProject = project
        projectManager.currentlyEditedScene = project.defaultScene
        baseActivityTestRule.launchActivity()

        onView(withText("DragMe")).check(matches(isDisplayed()))

        eyeButton().perform(click())
        onView(withText("DragMe")).check(doesNotExist())
        val inScene = project.defaultScene.spriteList.firstOrNull { it.name == "DragMe" }
        assertNotNull("Hiding a group must not delete its objects", inScene)
        assertTrue(inScene!!.isHiddenByGroup)

        eyeButton().perform(click())
        onView(withText("DragMe")).check(matches(isDisplayed()))
        assertFalse(inScene.isHiddenByGroup)
    }

    @Test
    fun dragSpriteIntoCollapsedGroup_expandsGroupAndKeepsObjectVisible() {
        val project = Project(
            ApplicationProvider.getApplicationContext(), "GroupUiCollapsedDragTest"
        )
        createdProjects.add(project.name)
        project.defaultScene.addSprite(Sprite("DragMe"))
        val group = GroupSprite("MyGroup")
        group.setCollapsed(true)
        project.defaultScene.addSprite(group)
        projectManager.currentProject = project
        projectManager.currentlyEditedScene = project.defaultScene
        baseActivityTestRule.launchActivity()

        onView(withId(R.id.recycler_view)).perform(
            actionOnItemAtPosition<RecyclerView.ViewHolder>(1, dragToPosition(2))
        )

        onView(withText("DragMe")).check(matches(isDisplayed()))
        val scene = projectManager.currentlyEditedScene
        val moved = scene.spriteList.firstOrNull { it.name == "DragMe" }
        assertNotNull("DragMe must still exist in the scene", moved)
        assertTrue(moved is GroupItemSprite)
        assertFalse(
            "Collapsed target group must expand on drop",
            group.isCollapsed
        )
    }

    @Test
    fun dragSpriteFromBelowIntoGroup_entersGroup() {
        val project = Project(
            ApplicationProvider.getApplicationContext(), "GroupUiDragFromBelowTest"
        )
        createdProjects.add(project.name)
        val group = GroupSprite("MyGroup")
        group.setCollapsed(false)
        project.defaultScene.addSprite(group)
        project.defaultScene.addSprite(Sprite("DragMe"))
        projectManager.currentProject = project
        projectManager.currentlyEditedScene = project.defaultScene
        baseActivityTestRule.launchActivity()

        // Visible list: Background(0), MyGroup(1), DragMe(2). Drag DragMe up
        // onto the group header above it.
        onView(withId(R.id.recycler_view)).perform(
            actionOnItemAtPosition<RecyclerView.ViewHolder>(2, dragToPosition(1))
        )

        onView(withText("DragMe")).check(matches(isDisplayed()))
        val scene = projectManager.currentlyEditedScene
        val moved = scene.spriteList.firstOrNull { it.name == "DragMe" }
        assertNotNull("DragMe must still exist in the scene", moved)
        assertTrue(
            "Dropping on a group header from below must enter the group",
            moved is GroupItemSprite
        )
        assertEquals(GroupHierarchy.getGroupId(group), moved!!.parentGroupId)
    }

    @Test
    fun realisticFlow_createObjectDragToGroupLeaveAndReturn_objectStillInGroup() {
        val project = Project(
            ApplicationProvider.getApplicationContext(), "GroupUiRealisticFlowTest"
        )
        createdProjects.add(project.name)
        projectManager.currentProject = project
        projectManager.currentlyEditedScene = project.defaultScene
        baseActivityTestRule.launchActivity()

        // 1) Create a group through the toolbar menu, like a user would.
        val overflowDescription = ApplicationProvider.getApplicationContext<android.content.Context>()
            .getString(androidx.appcompat.R.string.abc_action_menu_overflow_description)
        onView(withContentDescription(overflowDescription)).perform(click())
        onView(withText(R.string.new_group)).perform(click())
        onView(withText(R.string.ok)).inRoot(isDialog()).perform(click())
        val group = project.defaultScene.spriteList.filterIsInstance<GroupSprite>().first()
        onView(withText(group.name)).check(matches(isDisplayed()))

        // 2) Create an empty object through the + dialog.
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val expectedName = UniqueNameProvider().getUniqueNameInNameables(
            context.getString(R.string.default_sprite_name),
            project.defaultScene.spriteList
        )
        onView(withId(R.id.button_add)).perform(click())
        onView(withId(R.id.dialog_new_look_empty_object)).perform(click())
        onView(withText(R.string.ok)).inRoot(isDialog()).perform(click())
        onView(withText(expectedName)).check(matches(isDisplayed()))

        // 3) Drag the object (now below the collapsed group) up onto the group.
        onView(withId(R.id.recycler_view)).perform(
            actionOnItemAtPosition<RecyclerView.ViewHolder>(2, dragToPosition(1))
        )
        onView(withText(expectedName)).check(matches(isDisplayed()))

        // 4) Open the background in the editor and come back.
        val backgroundName = project.defaultScene.spriteList[0].name
        onView(withText(backgroundName)).perform(click())
        androidx.test.espresso.Espresso.pressBack()
        onView(withText(expectedName)).check(matches(isDisplayed()))

        val scene = projectManager.currentlyEditedScene
        val moved = scene.spriteList.firstOrNull { it.name == expectedName }
        assertNotNull("Object must still exist after leaving/returning", moved)
        assertTrue(moved is GroupItemSprite)
        assertEquals(GroupHierarchy.getGroupId(group), moved!!.parentGroupId)

        // 5) Recreate the activity (configuration change / process return):
        // the object must still be listed inside its group.
        val activity = baseActivityTestRule.activity
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .runOnMainSync { activity.recreate() }
        onView(withText(group.name)).check(matches(isDisplayed()))
        onView(withText(expectedName)).check(matches(isDisplayed()))
    }

    @Test
    fun nestedGroups_expandCollapseCycle_itemStaysInsideSubgroup() {
        val project = Project(
            ApplicationProvider.getApplicationContext(), "GroupUiNestedCycleTest"
        )
        createdProjects.add(project.name)
        val outer = GroupSprite("Grupo")
        outer.setCollapsed(true)
        project.defaultScene.addSprite(outer)
        val inner = GroupSprite("Grupo (1)")
        inner.setCollapsed(false)
        project.defaultScene.addSprite(inner)
        GroupHierarchy.reparent(project.defaultScene, inner, outer)
        val item = Sprite("Mi actor u objeto (2)")
        project.defaultScene.addSprite(item)
        GroupHierarchy.reparent(project.defaultScene, item, inner)
        projectManager.currentProject = project
        projectManager.currentlyEditedScene = project.defaultScene
        baseActivityTestRule.launchActivity()

        assertEquals(
            listOf("Background", "Grupo"),
            visibleItemNames()
        )
        onView(withText("Mi actor u objeto (2)")).check(doesNotExist())

        // Expand the outer group: subgroup and its object must appear.
        onView(withText("Grupo")).perform(click())
        assertEquals(
            listOf("Background", "Grupo", "Grupo (1)", "Mi actor u objeto (2)"),
            visibleItemNames()
        )
        onView(withText("Mi actor u objeto (2)")).check(matches(isDisplayed()))

        // Collapse again: everything below the outer group disappears.
        onView(withText("Grupo")).perform(click())
        assertEquals(listOf("Background", "Grupo"), visibleItemNames())
        onView(withText("Mi actor u objeto (2)")).check(doesNotExist())

        // Expand once more: the object must come back, still inside the subgroup.
        onView(withText("Grupo")).perform(click())
        assertEquals(
            listOf("Background", "Grupo", "Grupo (1)", "Mi actor u objeto (2)"),
            visibleItemNames()
        )
        onView(withText("Mi actor u objeto (2)")).check(matches(isDisplayed()))
        val scene = projectManager.currentlyEditedScene
        val moved = scene.spriteList.firstOrNull { it.name == "Mi actor u objeto (2)" }
        assertNotNull("Object must not be lost by collapse/expand cycles", moved)
        assertTrue(moved is GroupItemSprite)
        assertEquals(GroupHierarchy.getGroupId(inner), moved!!.parentGroupId)
    }

    private fun createNestedProject(
        projectName: String,
        outerCollapsed: Boolean,
        innerCollapsed: Boolean
    ): Triple<Project, GroupSprite, GroupSprite> {
        val project = Project(
            ApplicationProvider.getApplicationContext(), projectName
        )
        createdProjects.add(project.name)
        val outer = GroupSprite("Grupo")
        outer.setCollapsed(outerCollapsed)
        project.defaultScene.addSprite(outer)
        val inner = GroupSprite("Grupo (1)")
        inner.setCollapsed(innerCollapsed)
        project.defaultScene.addSprite(inner)
        GroupHierarchy.reparent(project.defaultScene, inner, outer)
        projectManager.currentProject = project
        projectManager.currentlyEditedScene = project.defaultScene
        return Triple(project, outer, inner)
    }

    @Test
    fun dragObjectFromBelowOntoSubgroupHeader_entersSubgroup() {
        val (project, outer, inner) = createNestedProject(
            "GroupUiNestedDragSubgroupTest", outerCollapsed = false, innerCollapsed = false
        )
        project.defaultScene.addSprite(Sprite("Mi actor u objeto (2)"))
        baseActivityTestRule.launchActivity()

        assertEquals(
            listOf("Background", "Grupo", "Grupo (1)", "Mi actor u objeto (2)"),
            visibleItemNames()
        )

        // Visible list: Background(0), Grupo(1), Grupo (1)(2), Object(3).
        // Drag the object up onto the subgroup header, like a user would.
        onView(withId(R.id.recycler_view)).perform(
            actionOnItemAtPosition<RecyclerView.ViewHolder>(3, dragToPosition(2))
        )

        onView(withText("Mi actor u objeto (2)")).check(matches(isDisplayed()))
        assertEquals(
            listOf("Background", "Grupo", "Grupo (1)", "Mi actor u objeto (2)"),
            visibleItemNames()
        )
        val scene = projectManager.currentlyEditedScene
        val moved = scene.spriteList.firstOrNull { it.name == "Mi actor u objeto (2)" }
        assertNotNull("Object must not be lost by the drag", moved)
        assertTrue("Object must become a group item", moved is GroupItemSprite)
        assertEquals(
            "Object dropped on the subgroup header must land inside the subgroup",
            GroupHierarchy.getGroupId(inner), moved!!.parentGroupId
        )
        assertFalse(inner.isCollapsed)
        assertFalse(outer.isCollapsed)
    }

    @Test
    fun dragObjectFromBelowOntoCollapsedOuterGroup_entersAndExpands() {
        val (project, outer, _) = createNestedProject(
            "GroupUiNestedDragOuterTest", outerCollapsed = true, innerCollapsed = false
        )
        project.defaultScene.addSprite(Sprite("Mi actor u objeto (2)"))
        baseActivityTestRule.launchActivity()

        // Outer group collapsed: only its header and the root object are visible.
        assertEquals(
            listOf("Background", "Grupo", "Mi actor u objeto (2)"),
            visibleItemNames()
        )

        // Visible list: Background(0), Grupo(1), Object(2). Drag up onto the header.
        onView(withId(R.id.recycler_view)).perform(
            actionOnItemAtPosition<RecyclerView.ViewHolder>(2, dragToPosition(1))
        )

        onView(withText("Mi actor u objeto (2)")).check(matches(isDisplayed()))
        val scene = projectManager.currentlyEditedScene
        val moved = scene.spriteList.firstOrNull { it.name == "Mi actor u objeto (2)" }
        assertNotNull("Object must not be lost by the drag", moved)
        assertTrue(moved is GroupItemSprite)
        assertEquals(GroupHierarchy.getGroupId(outer), moved!!.parentGroupId)
        assertFalse("Outer group must expand after the drop", outer.isCollapsed)
        assertEquals(
            listOf("Background", "Grupo", "Grupo (1)", "Mi actor u objeto (2)"),
            visibleItemNames()
        )
    }

    @Test
    fun dragObjectBetweenGroups_movesWithoutDuplicationOrLoss() {
        val (project, outer, inner) = createNestedProject(
            "GroupUiNestedMoveBetweenTest", outerCollapsed = false, innerCollapsed = false
        )
        val item = Sprite("Mi actor u objeto (2)")
        project.defaultScene.addSprite(item)
        GroupHierarchy.reparent(project.defaultScene, item, inner)
        baseActivityTestRule.launchActivity()

        assertEquals(
            listOf("Background", "Grupo", "Grupo (1)", "Mi actor u objeto (2)"),
            visibleItemNames()
        )

        // Step 1: drag the object up onto the subgroup header (stays inside).
        onView(withId(R.id.recycler_view)).perform(
            actionOnItemAtPosition<RecyclerView.ViewHolder>(3, dragToPosition(2))
        )
        onView(withText("Mi actor u objeto (2)")).check(matches(isDisplayed()))

        // Step 2: drag it further up onto the outer group header (moves out
        // of the subgroup into the outer group, without duplication).
        onView(withId(R.id.recycler_view)).perform(
            actionOnItemAtPosition<RecyclerView.ViewHolder>(3, dragToPosition(1))
        )

        onView(withText("Mi actor u objeto (2)")).check(matches(isDisplayed()))
        val scene = projectManager.currentlyEditedScene
        val matchesByName = scene.spriteList.filter { it.name == "Mi actor u objeto (2)" }
        assertEquals(
            "Object must exist exactly once after moving between groups",
            1, matchesByName.size
        )
        val moved = matchesByName.first()
        assertTrue(moved is GroupItemSprite)
        assertEquals(
            "Object must now be a direct child of the outer group",
            GroupHierarchy.getGroupId(outer), moved.parentGroupId
        )
        assertEquals(
            listOf("Background", "Grupo", "Grupo (1)", "Mi actor u objeto (2)"),
            visibleItemNames()
        )
    }

    @Test
    fun dragObjectJustBelowEmptySubgroupHeader_entersSubgroup() {
        val (project, _, inner) = createNestedProject(
            "GroupUiNestedDropBelowHeaderTest", outerCollapsed = false, innerCollapsed = false
        )
        project.defaultScene.addSprite(Sprite("OtherRoot"))
        project.defaultScene.addSprite(Sprite("Mi actor u objeto (2)"))
        baseActivityTestRule.launchActivity()

        assertEquals(
            listOf("Background", "Grupo", "Grupo (1)", "OtherRoot", "Mi actor u objeto (2)"),
            visibleItemNames()
        )

        // Drag the object up so it ends in the slot directly below the empty
        // subgroup header (last hovered row = OtherRoot). A user aiming "into
        // the group" by releasing just below its header must enter the group.
        onView(withId(R.id.recycler_view)).perform(
            actionOnItemAtPosition<RecyclerView.ViewHolder>(4, dragToPosition(3))
        )

        onView(withText("Mi actor u objeto (2)")).check(matches(isDisplayed()))
        val scene = projectManager.currentlyEditedScene
        val moved = scene.spriteList.firstOrNull { it.name == "Mi actor u objeto (2)" }
        assertNotNull("Object must not be lost by the drag", moved)
        assertTrue(moved is GroupItemSprite)
        assertEquals(
            "Dropping just below the subgroup header must enter the subgroup",
            GroupHierarchy.getGroupId(inner), moved!!.parentGroupId
        )
        assertEquals(
            listOf("Background", "Grupo", "Grupo (1)", "Mi actor u objeto (2)", "OtherRoot"),
            visibleItemNames()
        )
    }

    private fun visibleItemNames(): List<String> {
        var names: List<String> = emptyList()
        val activity = baseActivityTestRule.activity
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .runOnMainSync {
                val recyclerView = activity.findViewById<RecyclerView>(R.id.recycler_view)
                val adapter = recyclerView.adapter
                    as org.catrobat.catroid.ui.recyclerview.adapter.MultiViewSpriteAdapter
                names = adapter.items.map { it.name }
            }
        return names
    }

    private fun createProjectWithGroup(projectName: String): Project {
        val project = Project(ApplicationProvider.getApplicationContext(), projectName)
        createdProjects.add(project.name)
        project.defaultScene.addSprite(Sprite("DragMe"))
        val group = GroupSprite("MyGroup")
        group.setCollapsed(false)
        project.defaultScene.addSprite(group)
        projectManager.currentProject = project
        projectManager.currentlyEditedScene = project.defaultScene
        return project
    }

    private fun eyeButton() = onView(
        allOf(
            withId(R.id.group_visibility_button),
            isDescendantOfA(withId(R.id.view_holder_sprite_group)),
            hasSibling(withText("MyGroup"))
        )
    )

    private fun dragToPosition(targetPosition: Int): ViewAction {
        return GeneralSwipeAction(
            Swipe.SLOW,
            centerCoordinatesOf(targetPosition - 1),
            centerCoordinatesOf(targetPosition),
            Press.FINGER
        )
    }

    private fun centerCoordinatesOf(adapterPosition: Int): CoordinatesProvider {
        return object : CoordinatesProvider {
            override fun calculateCoordinates(view: View): FloatArray {
                val recyclerView = findRecyclerView(view)
                var target: View? = null
                for (i in 0 until recyclerView.childCount) {
                    val child = recyclerView.getChildAt(i)
                    if (recyclerView.getChildAdapterPosition(child) == adapterPosition) {
                        target = child
                        break
                    }
                }
                val item = target
                    ?: return GeneralLocation.CENTER.calculateCoordinates(view)
                val location = IntArray(2)
                item.getLocationOnScreen(location)
                return floatArrayOf(
                    location[0] + item.width / 2f,
                    location[1] + item.height / 2f
                )
            }
        }
    }

    private fun findRecyclerView(view: View): RecyclerView {
        var current: View? = view
        while (current != null && current !is RecyclerView) {
            current = current.parent as? View
        }
        return current as RecyclerView
    }
}
