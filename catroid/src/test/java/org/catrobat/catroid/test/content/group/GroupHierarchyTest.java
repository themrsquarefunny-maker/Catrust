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

import org.catrobat.catroid.content.GroupHierarchy;
import org.catrobat.catroid.content.GroupItemSprite;
import org.catrobat.catroid.content.GroupSprite;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.StartScript;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

@RunWith(JUnit4.class)
public class GroupHierarchyTest {

	private Scene scene;
	private Sprite background;

	@Before
	public void setUp() {
		scene = new Scene();
		background = new Sprite("Background");
		scene.getSpriteList().add(background);
	}

	private GroupSprite addGroup(String name) {
		GroupSprite group = new GroupSprite(name);
		scene.addSprite(group);
		return group;
	}

	private Sprite addPlain(String name) {
		Sprite sprite = new Sprite(name);
		scene.addSprite(sprite);
		return sprite;
	}

	private GroupItemSprite addItemToGroup(GroupSprite group, String name) {
		Sprite plain = addPlain(name);
		Sprite converted = GroupHierarchy.reparent(scene, plain, group);
		return (GroupItemSprite) converted;
	}

	private List<String> names(List<Sprite> sprites) {
		List<String> result = new ArrayList<>();
		for (Sprite sprite : sprites) {
			result.add(sprite.getName());
		}
		return result;
	}

	private Sprite findByName(String name) {
		for (Sprite sprite : scene.getSpriteList()) {
			if (name.equals(sprite.getName())) {
				return sprite;
			}
		}
		return null;
	}

	private boolean containsIdentity(Sprite target) {
		for (Sprite sprite : scene.getSpriteList()) {
			if (sprite == target) {
				return true;
			}
		}
		return false;
	}

	@Test
	public void flattenVisible_expandedGroup_showsGroupAndChildrenDepthFirst() {
		GroupSprite group = addGroup("Group");
		group.setCollapsed(false);
		addItemToGroup(group, "Item");
		addPlain("Root");

		assertEquals(java.util.Arrays.asList("Background", "Group", "Item", "Root"),
				names(GroupHierarchy.flattenVisible(scene)));
	}

	@Test
	public void flattenVisible_collapsedGroup_hidesChildrenButKeepsGroup() {
		GroupSprite group = addGroup("Group");
		group.setCollapsed(false);
		addItemToGroup(group, "Item");
		group.setCollapsed(true);
		addPlain("Root");

		assertEquals(java.util.Arrays.asList("Background", "Group", "Root"),
				names(GroupHierarchy.flattenVisible(scene)));
	}

	@Test
	public void reparent_plainSpriteIntoGroup_convertsSetsParentAndKeepsLookState() {
		GroupSprite group = addGroup("Group");
		Sprite plain = addPlain("Plain");
		plain.look.setPosition(42f, 7f);

		Sprite result = GroupHierarchy.reparent(scene, plain, group);

		assertTrue(result instanceof GroupItemSprite);
		assertNotSame(plain, result);
		assertFalse(containsIdentity(plain));
		assertTrue(containsIdentity(result));
		assertEquals(GroupHierarchy.getGroupId(group), result.getParentGroupId());
		assertEquals(42f, result.look.getX(), 0.001f);
		assertEquals(7f, result.look.getY(), 0.001f);
		// Depth-first canonical order: the item follows its group.
		assertTrue(scene.getSpriteList().indexOf(result) > scene.getSpriteList().indexOf(group));
	}

	@Test
	public void reparent_groupItemToRoot_convertsBackToPlainSprite() {
		GroupSprite group = addGroup("Group");
		GroupItemSprite item = addItemToGroup(group, "Item");

		Sprite result = GroupHierarchy.reparent(scene, item, null);

		assertFalse(result instanceof GroupItemSprite);
		assertFalse(result instanceof GroupSprite);
		assertNull(result.getParentGroupId());
		assertEquals(0, GroupHierarchy.getDepth(scene, result));
	}

	@Test
	public void reparent_subgroupIntoAnotherGroup_nestsIt() {
		GroupSprite outer = addGroup("Outer");
		GroupSprite inner = addGroup("Inner");
		GroupItemSprite item = addItemToGroup(inner, "Item");

		Sprite result = GroupHierarchy.reparent(scene, inner, outer);

		assertSame(inner, result);
		assertEquals(GroupHierarchy.getGroupId(outer), inner.getParentGroupId());
		assertEquals(GroupHierarchy.getGroupId(inner), item.getParentGroupId());
		assertEquals(2, GroupHierarchy.getDepth(scene, item));
		assertTrue(GroupHierarchy.getDescendants(scene, outer).contains(item));
	}

	@Test
	public void reparent_groupIntoOwnDescendant_isRejected() {
		GroupSprite outer = addGroup("Outer");
		GroupSprite inner = addGroup("Inner");
		GroupHierarchy.reparent(scene, inner, outer);

		Sprite result = GroupHierarchy.reparent(scene, outer, inner);

		assertSame(outer, result);
		assertNull(outer.getParentGroupId());
		assertEquals(GroupHierarchy.getGroupId(outer), inner.getParentGroupId());
	}

	@Test
	public void reparent_background_isNoOp() {
		GroupSprite group = addGroup("Group");

		Sprite result = GroupHierarchy.reparent(scene, background, group);

		assertSame(background, result);
		assertNull(result.getParentGroupId());
		assertSame(background, scene.getSpriteList().get(0));
	}

	@Test
	public void removeGroupKeepChildren_liftsNestedChildrenAndKeepsScripts() {
		GroupSprite outer = addGroup("Outer");
		GroupSprite inner = addGroup("Inner");
		GroupHierarchy.reparent(scene, inner, outer);
		GroupItemSprite item = addItemToGroup(inner, "Item");
		item.addScript(new StartScript());

		GroupHierarchy.removeGroupKeepChildren(scene, inner);

		assertFalse(containsIdentity(inner));
		assertTrue(containsIdentity(item));
		assertEquals(GroupHierarchy.getGroupId(outer), item.getParentGroupId());
		assertEquals(1, item.getScriptList().size());
		assertTrue(GroupHierarchy.getDescendants(scene, outer).contains(item));
	}

	@Test
	public void removeGroupKeepChildren_atRoot_convertsItemsToPlainSprites() {
		GroupSprite group = addGroup("Group");
		addItemToGroup(group, "Item");

		GroupHierarchy.removeGroupKeepChildren(scene, group);

		Sprite lifted = findByName("Item");
		assertFalse(lifted instanceof GroupItemSprite);
		assertNull(lifted.getParentGroupId());
		assertTrue(containsIdentity(lifted));
	}

	@Test
	public void removeGroupKeepChildren_emptyGroup_justRemovesIt() {
		GroupSprite group = addGroup("Empty");

		GroupHierarchy.removeGroupKeepChildren(scene, group);

		assertEquals(1, scene.getSpriteList().size());
		assertSame(background, scene.getSpriteList().get(0));
	}

	@Test
	public void setGroupVisible_hidesDescendantsWithoutTouchingOwnVisibilityOrScripts() {
		GroupSprite group = addGroup("Group");
		GroupSprite subgroup = addGroup("Subgroup");
		GroupHierarchy.reparent(scene, subgroup, group);
		GroupItemSprite item = addItemToGroup(subgroup, "Item");
		item.addScript(new StartScript());
		item.look.setLookVisible(true);
		assertTrue(item.look.isLookVisible());

		GroupHierarchy.setGroupVisible(scene, group, false);

		assertTrue(item.isHiddenByGroup());
		assertTrue(subgroup.isHiddenByGroup());
		assertFalse(item.look.isLookVisible());
		assertFalse(background.isHiddenByGroup());
		assertEquals(1, item.getScriptList().size());

		// The object's own Hide/Show state was never modified: showing the
		// group makes the object visible again without any other change.
		GroupHierarchy.setGroupVisible(scene, group, true);
		assertFalse(item.isHiddenByGroup());
		assertTrue(item.look.isLookVisible());
	}

	@Test
	public void checkForInvisibleSprites_orphanedItemBecomesPlainSprite() {
		GroupItemSprite orphan = new GroupItemSprite("Orphan");
		orphan.setParentGroupId("missing-group-id");
		scene.getSpriteList().add(orphan);

		scene.checkForInvisibleSprites();

		Sprite converted = findByName("Orphan");
		assertFalse(converted instanceof GroupItemSprite);
		assertNotSame(orphan, converted);
		assertTrue(containsIdentity(converted));
	}

	@Test
	public void applyVisualOrder_reordersSiblingsToMatchVisibleOrder() {
		addPlain("A");
		addPlain("B");
		addPlain("C");

		List<Sprite> visual = new ArrayList<>();
		visual.add(background);
		visual.add(findByName("C"));
		visual.add(findByName("A"));
		visual.add(findByName("B"));
		GroupHierarchy.applyVisualOrder(scene, visual);

		assertEquals(java.util.Arrays.asList("Background", "C", "A", "B"),
				names(scene.getSpriteList()));
	}

	@Test
	public void getDescendants_nested_returnsEveryNodeExactlyOnce() {
		GroupSprite outer = addGroup("Outer");
		GroupSprite inner = addGroup("Inner");
		GroupHierarchy.reparent(scene, inner, outer);
		addItemToGroup(inner, "Deep");
		addItemToGroup(outer, "Shallow");

		List<Sprite> descendants = GroupHierarchy.getDescendants(scene, outer);

		assertEquals(3, descendants.size());
		assertTrue(names(descendants).containsAll(java.util.Arrays.asList("Inner", "Deep", "Shallow")));
	}

	@Test
	public void addSprite_duplicateName_keepsOriginal_instance() {
		// Characterization of the Scene contract that the group-import
		// unique-name workaround relies on: Sprite.equals compares names, so
		// a second sprite with the same name is silently ignored.
		Sprite first = addPlain("Duplicate");
		Sprite second = new Sprite("Duplicate");

		scene.addSprite(second);

		assertEquals(2, scene.getSpriteList().size());
		assertSame(first, findByName("Duplicate"));
	}

	@Test
	public void nestedSubgroup_collapseExpandCycle_preservesItemInSubgroup() {
		GroupSprite outer = addGroup("Grupo");
		GroupSprite inner = addGroup("Grupo (1)");
		GroupHierarchy.reparent(scene, inner, outer);
		GroupItemSprite item = addItemToGroup(inner, "Mi actor u objeto (2)");
		inner.setCollapsed(false);
		outer.setCollapsed(true);

		// Collapsed outer group: neither subgroup nor item are visible, but
		// both must still exist in the scene list.
		scene.checkForInvisibleSprites();
		GroupHierarchy.reorderHierarchy(scene);
		assertEquals(java.util.Arrays.asList("Background", "Grupo"),
				names(GroupHierarchy.flattenVisible(scene)));
		assertTrue(containsIdentity(item));
		assertTrue(containsIdentity(inner));

		// Expand outer: subgroup and its item appear in depth-first order.
		outer.setCollapsed(false);
		scene.checkForInvisibleSprites();
		GroupHierarchy.reorderHierarchy(scene);
		assertEquals(
				java.util.Arrays.asList("Background", "Grupo", "Grupo (1)", "Mi actor u objeto (2)"),
				names(GroupHierarchy.flattenVisible(scene)));
		assertTrue(containsIdentity(item));
		assertEquals(GroupHierarchy.getGroupId(inner), item.getParentGroupId());

		// Collapse and expand again (repeat toggle must be lossless).
		outer.setCollapsed(true);
		scene.checkForInvisibleSprites();
		GroupHierarchy.reorderHierarchy(scene);
		assertEquals(java.util.Arrays.asList("Background", "Grupo"),
				names(GroupHierarchy.flattenVisible(scene)));
		outer.setCollapsed(false);
		scene.checkForInvisibleSprites();
		GroupHierarchy.reorderHierarchy(scene);
		assertEquals(
				java.util.Arrays.asList("Background", "Grupo", "Grupo (1)", "Mi actor u objeto (2)"),
				names(GroupHierarchy.flattenVisible(scene)));
		assertEquals(4, scene.getSpriteList().size());
	}

	@Test
	public void nestedSubgroup_itemDirectlyInOuterGroup_survivesCollapseExpand() {
		GroupSprite outer = addGroup("Grupo");
		GroupSprite inner = addGroup("Grupo (1)");
		GroupHierarchy.reparent(scene, inner, outer);
		GroupItemSprite item = addItemToGroup(outer, "Item");
		inner.setCollapsed(false);
		outer.setCollapsed(false);

		scene.checkForInvisibleSprites();
		GroupHierarchy.reorderHierarchy(scene);
		assertEquals(
				java.util.Arrays.asList("Background", "Grupo", "Grupo (1)", "Item"),
				names(GroupHierarchy.flattenVisible(scene)));

		outer.setCollapsed(true);
		scene.checkForInvisibleSprites();
		GroupHierarchy.reorderHierarchy(scene);
		assertEquals(java.util.Arrays.asList("Background", "Grupo"),
				names(GroupHierarchy.flattenVisible(scene)));
		assertTrue(containsIdentity(item));
		assertTrue(containsIdentity(inner));

		outer.setCollapsed(false);
		scene.checkForInvisibleSprites();
		GroupHierarchy.reorderHierarchy(scene);
		assertEquals(
				java.util.Arrays.asList("Background", "Grupo", "Grupo (1)", "Item"),
				names(GroupHierarchy.flattenVisible(scene)));
		assertEquals(GroupHierarchy.getGroupId(outer), item.getParentGroupId());
	}

	@Test
	public void reparent_plainSprite_convertedItemIsNotCollapsed() {
		GroupSprite group = addGroup("Group");
		Sprite plain = new Sprite("Plain");
		scene.addSprite(plain);
		Sprite result = GroupHierarchy.reparent(scene, plain, group);
		assertTrue(result instanceof GroupItemSprite);
		assertFalse("A freshly incorporated object must be rendered visible",
				((GroupItemSprite) result).isCollapsed());
	}

	@Test
	public void convert_groupItemToPlain_keepsScriptsAndLookPosition() {
		GroupSprite group = addGroup("Group");
		GroupItemSprite item = addItemToGroup(group, "Item");
		item.addScript(new StartScript());
		item.look.setPosition(11f, 22f);

		Sprite converted = GroupHierarchy.reparent(scene, item, null);

		assertEquals(1, converted.getScriptList().size());
		assertEquals(11f, converted.look.getX(), 0.001f);
		assertEquals(22f, converted.look.getY(), 0.001f);
	}
}
