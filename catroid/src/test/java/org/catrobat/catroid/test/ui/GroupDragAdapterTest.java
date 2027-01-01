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
package org.catrobat.catroid.test.ui;

import org.catrobat.catroid.content.GroupHierarchy;
import org.catrobat.catroid.content.GroupItemSprite;
import org.catrobat.catroid.content.GroupSprite;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.ui.recyclerview.adapter.MultiViewSpriteAdapter;
import org.junit.Before;
import org.junit.Test;
import android.os.Build;

import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Regression tests for the drag-and-drop crash in the object tree: move events
 * may carry invalid positions and must never rebuild the hierarchy while the
 * drag is still running.
 */
// Robolectric is required here: RecyclerView.Adapter.notify* touches
// android.database.Observable, which is an uninitialized stub in plain
// JVM unit tests (returnDefaultValues) and crashes with an NPE.
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P)
public class GroupDragAdapterTest {

	private Scene scene;
	private GroupSprite group;
	private Sprite plain;
	private MultiViewSpriteAdapter adapter;

	@Before
	public void setUp() {
		scene = new Scene();
		scene.getSpriteList().add(new Sprite("Background"));
		group = new GroupSprite("Group");
		group.setCollapsed(false);
		scene.addSprite(group);

		Sprite itemPlain = new Sprite("Item");
		scene.addSprite(itemPlain);
		GroupHierarchy.reparent(scene, itemPlain, group);

		plain = new Sprite("Plain");
		scene.addSprite(plain);
		GroupHierarchy.reorderHierarchy(scene);

		List<Sprite> visible = new ArrayList<>(GroupHierarchy.flattenVisible(scene));
		adapter = new MultiViewSpriteAdapter(visible, scene);
		// Expected visible order: Background(0), Group(1), Item(2), Plain(3)
		assertEquals("Plain", adapter.getItems().get(3).getName());
	}

	@Test
	public void onItemMove_invalidPositions_neverCrashAndReturnFalse() {
		assertFalse(adapter.onItemMove(-1, 1));
		assertFalse(adapter.onItemMove(1, -1));
		assertFalse(adapter.onItemMove(0, 2));
		assertFalse(adapter.onItemMove(2, 0));
		assertFalse(adapter.onItemMove(3, 99));
		assertEquals("Plain", adapter.getItems().get(3).getName());
	}

	@Test
	public void onItemMove_duringDrag_onlySwapsVisuallyWithoutReparenting() {
		boolean moved = adapter.onItemMove(3, 2);

		assertTrue(moved);
		// Visual order changed immediately...
		assertEquals("Plain", adapter.getItems().get(2).getName());
		// ...but the scene hierarchy is untouched until the drop.
		for (Sprite sprite : scene.getSpriteList()) {
			if ("Plain".equals(sprite.getName())) {
				assertNull(sprite.getParentGroupId());
			}
		}
	}

	@Test
	public void applyPendingDragReparent_afterDrop_movesSpriteIntoGroup() {
		assertTrue(adapter.onItemMove(3, 2));
		adapter.applyPendingDragReparent();

		Sprite inScene = null;
		for (Sprite sprite : scene.getSpriteList()) {
			if ("Plain".equals(sprite.getName())) {
				inScene = sprite;
			}
		}
		assertTrue(inScene instanceof GroupItemSprite);
		assertEquals(GroupHierarchy.getGroupId(group), inScene.getParentGroupId());
		// The adapter list was updated to the converted instance as well.
		assertTrue(adapter.getItems().contains(inScene));
	}

	@Test
	public void applyPendingDragReparent_withoutDrag_isNoOp() {
		int sizeBefore = scene.getSpriteList().size();

		adapter.applyPendingDragReparent();

		assertEquals(sizeBefore, scene.getSpriteList().size());
		assertNull(plain.getParentGroupId());
	}
}
