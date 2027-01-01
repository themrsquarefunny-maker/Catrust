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
package org.catrobat.catroid.test.content.group;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.catrobat.catroid.content.GroupHierarchy;
import org.catrobat.catroid.content.GroupItemSprite;
import org.catrobat.catroid.content.GroupSprite;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.io.XstreamSerializer;
import org.catrobat.catroid.test.utils.TestUtils;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Runs the group hierarchy operations on a real Android runtime (emulator in
 * CI), complementing the Robolectric/JVM unit tests.
 */
@RunWith(AndroidJUnit4.class)
public class GroupInstrumentedTest {

	@Test
	public void groupOperations_onDeviceRuntime() {
		Scene scene = new Scene();
		scene.getSpriteList().add(new Sprite("Background"));

		GroupSprite group = new GroupSprite("Group");
		group.setCollapsed(false);
		scene.addSprite(group);

		Sprite plain = new Sprite("Plain");
		scene.addSprite(plain);

		Sprite converted = GroupHierarchy.reparent(scene, plain, group);
		assertTrue(converted instanceof GroupItemSprite);
		assertEquals(GroupHierarchy.getGroupId(group), converted.getParentGroupId());

		GroupHierarchy.setGroupVisible(scene, group, false);
		assertTrue(converted.isHiddenByGroup());
		assertFalse(converted.look.isLookVisible());

		GroupHierarchy.setGroupVisible(scene, group, true);
		assertFalse(converted.isHiddenByGroup());
		assertTrue(converted.look.isLookVisible());

		assertEquals(3, GroupHierarchy.flattenVisible(scene).size());
	}

	/**
	 * Regression test for "objects disappear after being put into groups":
	 * the hierarchy must survive a real save + reload cycle (code.xml) with
	 * sprite types, group id, parent link and expanded state intact.
	 */
	@Test
	public void groupHierarchy_survivesSaveAndReload() throws Exception {
		Context context = ApplicationProvider.getApplicationContext();
		String projectName = "GroupRoundtripTest";
		try {
			Project project = new Project(context, projectName);
			Scene scene = project.getDefaultScene();

			GroupSprite group = new GroupSprite("MyGroup");
			group.setCollapsed(false);
			scene.addSprite(group);

			Sprite item = new Sprite("Item");
			scene.addSprite(item);
			GroupHierarchy.reparent(scene, item, group);

			Sprite root = new Sprite("Root");
			scene.addSprite(root);
			GroupHierarchy.reorderHierarchy(scene);

			String groupId = GroupHierarchy.getGroupId(group);
			assertTrue(XstreamSerializer.getInstance().saveProject(project));

			Project loaded = XstreamSerializer.getInstance()
					.loadProject(project.getDirectory(), context);
			assertNotNull("Project must reload from code.xml", loaded);
			Scene loadedScene = loaded.getDefaultScene();

			Sprite loadedGroup = null;
			Sprite loadedItem = null;
			Sprite loadedRoot = null;
			for (Sprite sprite : loadedScene.getSpriteList()) {
				if ("MyGroup".equals(sprite.getName())) {
					loadedGroup = sprite;
				} else if ("Item".equals(sprite.getName())) {
					loadedItem = sprite;
				} else if ("Root".equals(sprite.getName())) {
					loadedRoot = sprite;
				}
			}
			assertNotNull("Group must survive save/reload", loadedGroup);
			assertNotNull("Grouped object must survive save/reload", loadedItem);
			assertNotNull("Root object must survive save/reload", loadedRoot);
			assertTrue("Group header must reload as GroupSprite",
					loadedGroup instanceof GroupSprite);
			assertTrue("Grouped object must reload as GroupItemSprite",
					loadedItem instanceof GroupItemSprite);
			assertFalse("Root object must reload as plain Sprite",
					loadedRoot instanceof GroupItemSprite
							|| loadedRoot instanceof GroupSprite);
			assertEquals(groupId, ((GroupSprite) loadedGroup).getGroupId());
			assertEquals(groupId, loadedItem.getParentGroupId());
			assertFalse("Expanded state must survive save/reload",
					((GroupSprite) loadedGroup).isCollapsed());

			boolean itemVisibleInTree = false;
			for (Sprite sprite : GroupHierarchy.flattenVisible(loadedScene)) {
				if ("Item".equals(sprite.getName())) {
					itemVisibleInTree = true;
				}
			}
			assertTrue("Grouped object must be visible in the tree after reload",
					itemVisibleInTree);
		} finally {
			TestUtils.deleteProjects(projectName);
		}
	}
}
