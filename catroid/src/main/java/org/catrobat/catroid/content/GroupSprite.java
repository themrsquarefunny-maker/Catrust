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

import android.util.Log;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.common.LookData;
import org.catrobat.catroid.content.eventids.EventId;
import org.catrobat.catroid.io.XStreamFieldKeyOrder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Programmable container node. It is NOT a visual actor: it has no look/rendering,
 * but it owns scripts/events (inherited from Sprite), can be nested, controls the
 * visibility of all descendants through its eye flag and can start/stop the scripts
 * of its whole subtree independently.
 */
@XStreamFieldKeyOrder({
		"name",
		"lookList",
		"soundList",
		"scriptList",
		"nfcTagList",
		"userVariables",
		"userLists",
		"userDefinedBrickList",
		"parentGroupId",
		"groupId",
		"groupVisible",
		"expanded",
		"scopedBroadcasts"
})
public class GroupSprite extends Sprite {

	private static final long serialVersionUID = 1L;

	private String groupId;
	private Boolean groupVisible;
	private Boolean expanded;
	private Boolean scopedBroadcasts;

	private transient boolean collapsed = true;

	public GroupSprite() {
		super();
	}

	public GroupSprite(String name) {
		super(name);
	}

	public String getGroupId() {
		return groupId;
	}

	public void setGroupId(String groupId) {
		this.groupId = groupId;
	}

	public String getStableGroupId() {
		return GroupHierarchy.getGroupId(this);
	}

	public boolean isGroupVisible() {
		return groupVisible == null || groupVisible;
	}

	public void setGroupVisible(boolean groupVisible) {
		this.groupVisible = groupVisible;
	}

	public boolean isScopedBroadcasts() {
		return Boolean.TRUE.equals(scopedBroadcasts);
	}

	public void setScopedBroadcasts(boolean scopedBroadcasts) {
		this.scopedBroadcasts = scopedBroadcasts;
	}

	public List<Sprite> getDescendants() {
		Scene scene = ProjectManager.getInstance().getCurrentlyPlayingScene();
		if (scene == null) {
			scene = ProjectManager.getInstance().getCurrentlyEditedScene();
		}
		if (scene == null) {
			return new ArrayList<>();
		}
		return GroupHierarchy.getDescendants(scene, this);
	}

	/** Legacy accessor kept for compatibility; returns all GroupItemSprite descendants. */
	public List<GroupItemSprite> getGroupItems() {
		List<GroupItemSprite> groupItems = new ArrayList<>();
		for (Sprite sprite : getDescendants()) {
			if (sprite instanceof GroupItemSprite) {
				groupItems.add((GroupItemSprite) sprite);
			}
		}
		return groupItems;
	}

	public boolean isCollapsed() {
		return expanded != null ? !expanded : collapsed;
	}

	public void setCollapsed(boolean collapsed) {
		this.collapsed = collapsed;
		this.expanded = !collapsed;
	}

	public int getNumberOfItems() {
		return getDescendants().size();
	}

	/** Starts this group's scripts and all descendant scripts (EventId.START). */
	public void startSubtreeScripts(Scene scene) {
		// Stop first: initializeEventThreads recreates threads, but previously
		// scheduled sequences must be removed or scripts would run twice.
		stopSubtreeScripts(scene);
		startSubtreeScripts(scene, new ArrayList<>());
	}

	private void startSubtreeScripts(Scene scene, List<GroupSprite> visited) {
		if (visited.contains(this)) {
			return;
		}
		visited.add(this);
		initializeEventThreads(EventId.START);
		initConditionScriptTriggers();
		initIfConditionBrickTriggers();
		for (Sprite child : GroupHierarchy.getDirectChildren(scene, this)) {
			if (child instanceof GroupSprite) {
				((GroupSprite) child).startSubtreeScripts(scene, visited);
			} else {
				child.initializeEventThreads(EventId.START);
				child.initConditionScriptTriggers();
				child.initIfConditionBrickTriggers();
			}
		}
	}

	/** Stops all running script threads of this group's subtree only. */
	public void stopSubtreeScripts(Scene scene) {
		stopSubtreeScripts(scene, new ArrayList<>());
	}

	private void stopSubtreeScripts(Scene scene, List<GroupSprite> visited) {
		if (visited.contains(this)) {
			return;
		}
		visited.add(this);
		for (Script script : getScriptList()) {
			look.removeThreadsWithScript(script);
		}
		resetConditionScriptTriggers();
		for (Sprite child : GroupHierarchy.getDirectChildren(scene, this)) {
			if (child instanceof GroupSprite) {
				((GroupSprite) child).stopSubtreeScripts(scene, visited);
			} else {
				for (Script script : child.getScriptList()) {
					child.look.removeThreadsWithScript(script);
				}
				child.resetConditionScriptTriggers();
			}
		}
	}

	public static List<Sprite> getSpritesFromGroupWithGroupName(String groupName, List<Sprite> sprites) {
		for (Sprite sprite : sprites) {
			if (sprite instanceof GroupSprite && groupName.equals(sprite.getName())) {
				return GroupHierarchy.getDescendants(sprites, (GroupSprite) sprite);
			}
		}
		return new ArrayList<>();
	}

	@Override
	public void createCollisionPolygons() {
		Log.i("GroupSprite", "Creating Collision Polygons for all Sprites of group!");
		for (Sprite sprite : getDescendants()) {
			for (LookData lookData : sprite.getLookList()) {
				lookData.getCollisionInformation().calculate();
			}
		}
	}

	public static String newGroupId() {
		return UUID.randomUUID().toString();
	}
}
