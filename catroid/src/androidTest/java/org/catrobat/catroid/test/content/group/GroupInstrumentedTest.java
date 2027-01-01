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

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.catrobat.catroid.content.GroupHierarchy;
import org.catrobat.catroid.content.GroupItemSprite;
import org.catrobat.catroid.content.GroupSprite;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Sprite;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
}
