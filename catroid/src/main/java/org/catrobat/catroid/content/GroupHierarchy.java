/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2026 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.content;

import org.catrobat.catroid.stage.StageActivity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Resolves and maintains the hierarchy of programmable groups inside a scene.
 *
 * The canonical serialized representation remains Scene.spriteList (a flat, depth-first
 * ordered list). Parent/child relations are stored on Sprite.parentGroupId and
 * GroupSprite.groupId. Projects created before hierarchical groups had no ids: their
 * flat GroupItemSprite runs are still interpreted with the legacy positional rule,
 * so existing projects load and behave unchanged.
 */
public final class GroupHierarchy {

	private GroupHierarchy() {
	}

	public static String getGroupId(GroupSprite group) {
		if (group.getGroupId() == null) {
			group.setGroupId(UUID.randomUUID().toString());
		}
		return group.getGroupId();
	}

	public static GroupSprite findParentGroup(List<Sprite> spriteList, Sprite sprite) {
		if (sprite == null || spriteList == null) {
			return null;
		}
		String parentId = sprite.getParentGroupId();
		if (parentId != null) {
			for (Sprite candidate : spriteList) {
				if (candidate instanceof GroupSprite
						&& parentId.equals(getGroupId((GroupSprite) candidate))) {
					return (GroupSprite) candidate;
				}
			}
			return null;
		}
		// Legacy flat groups: GroupItemSprite belongs to the nearest preceding GroupSprite
		// with only GroupItemSprite entries in between.
		if (sprite instanceof GroupItemSprite) {
			int index = spriteList.indexOf(sprite);
			for (int i = index - 1; i >= 0; i--) {
				Sprite previous = spriteList.get(i);
				if (previous instanceof GroupSprite) {
					int legacyItemCount = 0;
					for (int j = i + 1; j < index; j++) {
						if (!(spriteList.get(j) instanceof GroupItemSprite)
								|| spriteList.get(j).getParentGroupId() != null) {
							legacyItemCount = -1;
							break;
						}
						legacyItemCount++;
					}
					if (legacyItemCount >= 0) {
						return (GroupSprite) previous;
					}
					return null;
				}
				if (!(previous instanceof GroupItemSprite) || previous.getParentGroupId() != null) {
					return null;
				}
			}
		}
		return null;
	}

	public static GroupSprite findParentGroup(Scene scene, Sprite sprite) {
		return findParentGroup(scene.getSpriteList(), sprite);
	}

	public static List<Sprite> getDirectChildren(List<Sprite> spriteList, GroupSprite group) {
		List<Sprite> children = new ArrayList<>();
		if (group == null || spriteList == null) {
			return children;
		}
		String groupId = getGroupId(group);
		int groupIndex = spriteList.indexOf(group);
		boolean inLegacyRun = groupIndex >= 0;

		for (int i = 0; i < spriteList.size(); i++) {
			Sprite candidate = spriteList.get(i);
			if (candidate == group) {
				continue;
			}
			if (groupId.equals(candidate.getParentGroupId())) {
				children.add(candidate);
				inLegacyRun = false;
			} else if (inLegacyRun && i > groupIndex) {
				if (candidate instanceof GroupItemSprite && candidate.getParentGroupId() == null) {
					children.add(candidate);
				} else {
					inLegacyRun = false;
				}
			}
		}
		return children;
	}

	public static List<Sprite> getDirectChildren(Scene scene, GroupSprite group) {
		return getDirectChildren(scene.getSpriteList(), group);
	}

	public static List<Sprite> getDescendants(List<Sprite> spriteList, GroupSprite group) {
		List<Sprite> descendants = new ArrayList<>();
		collectDescendants(spriteList, group, descendants, new HashSet<>());
		return descendants;
	}

	public static List<Sprite> getDescendants(Scene scene, GroupSprite group) {
		return getDescendants(scene.getSpriteList(), group);
	}

	private static void collectDescendants(List<Sprite> spriteList, GroupSprite parent,
			List<Sprite> result, Set<GroupSprite> visited) {
		if (parent == null || !visited.add(parent)) {
			return;
		}
		for (Sprite child : getDirectChildren(spriteList, parent)) {
			result.add(child);
			if (child instanceof GroupSprite) {
				collectDescendants(spriteList, (GroupSprite) child, result, visited);
			}
		}
	}

	/** True if sprite itself belongs to the group with groupId or is nested inside it. */
	public static boolean isInGroup(Scene scene, Sprite sprite, String groupId) {
		if (sprite == null || groupId == null) {
			return false;
		}
		Set<Sprite> visited = new HashSet<>();
		Sprite current = sprite;
		while (current != null && visited.add(current)) {
			if (current instanceof GroupSprite && groupId.equals(getGroupId((GroupSprite) current))) {
				return true;
			}
			String parentId = current.getParentGroupId();
			if (parentId != null && parentId.equals(groupId)) {
				return true;
			}
			current = findParentGroup(scene, current);
		}
		return false;
	}

	public static int getDepth(List<Sprite> spriteList, Sprite sprite) {
		int depth = 0;
		GroupSprite parent = findParentGroup(spriteList, sprite);
		while (parent != null && depth < 64) {
			depth++;
			parent = findParentGroup(spriteList, parent);
		}
		return depth;
	}

	public static int getDepth(Scene scene, Sprite sprite) {
		return getDepth(scene.getSpriteList(), sprite);
	}

	/** Flat list for the object tree UI: background followed by expanded tree nodes. */
	public static List<Sprite> flattenVisible(Scene scene) {
		List<Sprite> result = new ArrayList<>();
		if (scene.getSpriteList().isEmpty()) {
			return result;
		}
		result.add(scene.getSpriteList().get(0));
		List<Sprite> all = scene.getSpriteList();
		for (Sprite root : all) {
			if (root == all.get(0) || findParentGroup(all, root) != null) {
				continue;
			}
			appendVisibleNode(all, root, result, new HashSet<>());
		}
		return result;
	}

	private static void appendVisibleNode(List<Sprite> all, Sprite node, List<Sprite> result,
			Set<Sprite> visited) {
		if (!visited.add(node)) {
			return;
		}
		result.add(node);
		if (node instanceof GroupSprite && !((GroupSprite) node).isCollapsed()) {
			for (Sprite child : getDirectChildren(all, (GroupSprite) node)) {
				appendVisibleNode(all, child, result, visited);
			}
		}
	}

	/**
	 * Recomputes the transient hiddenByGroup flag of all descendants from persisted
	 * group visibility. Hiding a group never changes Look.lookVisible or stops scripts.
	 */
	public static void applyVisibility(Scene scene, List<Sprite> stageSprites) {
		if (stageSprites == null || stageSprites.isEmpty()) {
			return;
		}
		for (Sprite sprite : stageSprites) {
			sprite.setHiddenByGroup(false);
		}
		Sprite background = stageSprites.get(0);
		for (Sprite root : new ArrayList<>(stageSprites)) {
			if (root == background || findParentGroup(stageSprites, root) != null) {
				continue;
			}
			applyVisibilityToNode(stageSprites, root, false, new HashSet<>());
		}
	}

	private static void applyVisibilityToNode(List<Sprite> spriteList, Sprite node,
			boolean parentHidden, Set<Sprite> visited) {
		if (!visited.add(node)) {
			return;
		}
		boolean hidden = parentHidden;
		if (node instanceof GroupSprite) {
			hidden = hidden || !((GroupSprite) node).isGroupVisible();
		}
		node.setHiddenByGroup(hidden);
		if (node instanceof GroupSprite) {
			for (Sprite child : getDirectChildren(spriteList, (GroupSprite) node)) {
				applyVisibilityToNode(spriteList, child, hidden, visited);
			}
		}
	}

	public static void refreshStageVisibility(Scene scene) {
		if (scene == null) {
			return;
		}
		applyVisibility(scene, scene.getSpriteList());
		if (StageActivity.stageListener != null) {
			StageActivity.stageListener.refreshGroupVisibility();
		}
	}

	public static void setGroupVisible(Scene scene, GroupSprite group, boolean visible) {
		group.setGroupVisible(visible);
		refreshStageVisibility(scene);
	}

	/**
	 * Resolves the sprite instance that is actually contained in the scene list.
	 * Callers may hold a stale reference (e.g. the pre-convert object after a
	 * Sprite.convert() replacement); identity is preferred, then Sprite's
	 * name-based equality as fallback.
	 */
	public static Sprite resolveInScene(Scene scene, Sprite sprite) {
		if (scene == null || sprite == null) {
			return sprite;
		}
		for (Sprite candidate : scene.getSpriteList()) {
			if (candidate == sprite) {
				return candidate;
			}
		}
		for (Sprite candidate : scene.getSpriteList()) {
			if (candidate.equals(sprite)) {
				return candidate;
			}
		}
		return sprite;
	}

	/**
	 * Moves a sprite (object or subgroup) under a new parent group, or to root if null.
	 * Returns the sprite instance now contained in the scene (may be a converted
	 * replacement); callers must use the return value instead of stale references.
	 */
	public static Sprite reparent(Scene scene, Sprite sprite, GroupSprite newParent) {
		if (scene == null || scene.getSpriteList().isEmpty()) {
			return sprite;
		}
		sprite = resolveInScene(scene, sprite);
		if (sprite == null || sprite == scene.getBackgroundSprite()) {
			return sprite;
		}
		if (newParent != null) {
			if (newParent == sprite || (sprite instanceof GroupSprite
					&& getDescendants(scene, (GroupSprite) sprite).contains(newParent))) {
				return sprite;
			}
			getGroupId(newParent);
			if (!(sprite instanceof GroupSprite) && !(sprite instanceof GroupItemSprite)) {
				sprite.setConvertToGroupItemSprite(true);
				Sprite converted = sprite.convert();
				int index = scene.getSpriteList().indexOf(sprite);
				if (index >= 0) {
					scene.getSpriteList().set(index, converted);
				}
				sprite = converted;
			}
		} else if (sprite instanceof GroupItemSprite) {
			sprite.setConvertToSprite(true);
			Sprite converted = sprite.convert();
			int index = scene.getSpriteList().indexOf(sprite);
			if (index >= 0) {
				scene.getSpriteList().set(index, converted);
			}
			sprite = converted;
		}
		sprite.setParentGroupId(newParent == null ? null : getGroupId(newParent));
		reorderHierarchy(scene);
		refreshStageVisibility(scene);
		return sprite;
	}

	/** Deletes a group without deleting its contents, lifting children one level. */
	public static void removeGroupKeepChildren(Scene scene, GroupSprite group) {
		String parentId = group.getParentGroupId();
		for (Sprite child : getDirectChildren(scene, group)) {
			if (child instanceof GroupSprite) {
				child.setParentGroupId(parentId);
			} else {
				child.setParentGroupId(parentId);
				if (parentId == null && child instanceof GroupItemSprite) {
					child.setConvertToSprite(true);
					Sprite converted = child.convert();
					int index = scene.getSpriteList().indexOf(child);
					if (index >= 0) {
						scene.getSpriteList().set(index, converted);
					}
				}
			}
		}
		// Only the group container is removed; its children's media files are untouched.
		scene.removeSprite(group);
		reorderHierarchy(scene);
		refreshStageVisibility(scene);
	}

	/** Keeps only top-most selected nodes so subtree operations never duplicate descendants. */
	public static List<Sprite> filterTopLevelSelected(Scene scene, List<Sprite> selected) {
		List<Sprite> topLevel = new ArrayList<>();
		for (Sprite candidate : selected) {
			if (candidate == null) {
				continue;
			}
			boolean hasSelectedAncestor = false;
			GroupSprite parent = findParentGroup(scene, candidate);
			Set<Sprite> visited = new HashSet<>();
			while (parent != null && visited.add(parent)) {
				if (selected.contains(parent)) {
					hasSelectedAncestor = true;
					break;
				}
				parent = findParentGroup(scene, parent);
			}
			if (!hasSelectedAncestor) {
				topLevel.add(candidate);
			}
		}
		return topLevel;
	}

	private static void appendSubtree(List<Sprite> all, Sprite node, List<Sprite> ordered,
			Set<Sprite> visited) {
		if (node == null || !visited.add(node)) {
			return;
		}
		ordered.add(node);
		if (node instanceof GroupSprite) {
			for (Sprite child : getDirectChildren(all, (GroupSprite) node)) {
				appendSubtree(all, child, ordered, visited);
			}
		}
	}

	/**
	 * Reorders siblings inside the flat scene list to match the order currently
	 * shown in the tree UI. Sprites hidden inside collapsed groups are not in
	 * visualItems; they keep their relative scene order after visible siblings.
	 */
	public static void applyVisualOrder(Scene scene, List<Sprite> visualItems) {
		if (scene == null || visualItems == null || scene.getSpriteList().isEmpty()) {
			return;
		}
		List<Sprite> all = scene.getSpriteList();
		Sprite background = all.get(0);
		java.util.Map<Sprite, Integer> visualIndex = new java.util.IdentityHashMap<>();
		for (int i = 0; i < visualItems.size(); i++) {
			visualIndex.put(visualItems.get(i), i);
		}
		List<Sprite> ordered = new ArrayList<>();
		Set<Sprite> visited = new HashSet<>();
		ordered.add(background);
		visited.add(background);
		for (Sprite root : sortedChildren(all, null, visualIndex)) {
			appendSubtreeInVisualOrder(all, root, ordered, visited, visualIndex);
		}
		for (Sprite leftover : all) {
			if (!visited.contains(leftover)) {
				appendSubtreeInVisualOrder(all, leftover, ordered, visited, visualIndex);
			}
		}
		all.clear();
		all.addAll(ordered);
	}

	private static List<Sprite> sortedChildren(List<Sprite> all, GroupSprite parent,
			java.util.Map<Sprite, Integer> visualIndex) {
		List<Sprite> children = new ArrayList<>();
		if (parent == null) {
			for (Sprite candidate : all) {
				if (candidate != all.get(0) && findParentGroup(all, candidate) == null) {
					children.add(candidate);
				}
			}
		} else {
			children.addAll(getDirectChildren(all, parent));
		}
		children.sort((a, b) -> {
			int ia = visualIndex.getOrDefault(a, Integer.MAX_VALUE);
			int ib = visualIndex.getOrDefault(b, Integer.MAX_VALUE);
			return Integer.compare(ia, ib);
		});
		return children;
	}

	private static void appendSubtreeInVisualOrder(List<Sprite> all, Sprite node, List<Sprite> ordered,
			Set<Sprite> visited, java.util.Map<Sprite, Integer> visualIndex) {
		if (node == null || !visited.add(node)) {
			return;
		}
		ordered.add(node);
		if (node instanceof GroupSprite) {
			for (Sprite child : sortedChildren(all, (GroupSprite) node, visualIndex)) {
				appendSubtreeInVisualOrder(all, child, ordered, visited, visualIndex);
			}
		}
	}

	/** Restores depth-first order in the flat scene list so serialization stays canonical. */
	public static void reorderHierarchy(Scene scene) {
		List<Sprite> current = new ArrayList<>(scene.getSpriteList());
		if (current.isEmpty()) {
			return;
		}
		Sprite background = current.remove(0);
		List<Sprite> ordered = new ArrayList<>();
		Set<Sprite> visited = new HashSet<>();
		for (Sprite root : current) {
			if (findParentGroup(current, root) == null) {
				appendSubtree(current, root, ordered, visited);
			}
		}
		for (Sprite leftover : current) {
			if (!visited.contains(leftover)) {
				appendSubtree(current, leftover, ordered, visited);
			}
		}
		scene.getSpriteList().clear();
		scene.getSpriteList().add(background);
		scene.getSpriteList().addAll(ordered);
	}
}
