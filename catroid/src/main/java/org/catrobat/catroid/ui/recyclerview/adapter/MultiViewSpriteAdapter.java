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

package org.catrobat.catroid.ui.recyclerview.adapter;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.R;
import org.catrobat.catroid.content.GroupHierarchy;
import org.catrobat.catroid.content.GroupItemSprite;
import org.catrobat.catroid.content.GroupSprite;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.ui.recyclerview.viewholder.CheckableViewHolder;
import org.catrobat.catroid.ui.recyclerview.viewholder.ExtendedViewHolder;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import androidx.annotation.IntDef;
import androidx.core.content.res.ResourcesCompat;

import static android.view.View.GONE;

public class MultiViewSpriteAdapter extends SpriteAdapter {

	public static final String TAG = MultiViewSpriteAdapter.class.getSimpleName();

	public interface OnGroupVisibilityClickListener {
		void onGroupVisibilityClick(GroupSprite group);
	}

	@Retention(RetentionPolicy.SOURCE)
	@IntDef({BACKGROUND, SPRITE_SINGLE, SPRITE_GROUP, SPRITE_GROUP_ITEM})
	@interface ViewType {}
	private static final int BACKGROUND = 0;
	private static final int SPRITE_SINGLE = 1;
	private static final int SPRITE_GROUP = 2;
	private static final int SPRITE_GROUP_ITEM = 3;

	private View backgroundView;
	private Scene scene;
	private OnGroupVisibilityClickListener visibilityListener;
	private Sprite pendingMovedSprite;
	private boolean pendingReparentSet;
	private GroupSprite pendingNewParent;

	public MultiViewSpriteAdapter(List<Sprite> items) {
		this(items, null);
	}

	public MultiViewSpriteAdapter(List<Sprite> items, Scene scene) {
		super(items);
		this.scene = scene;
	}

	public void setScene(Scene scene) {
		this.scene = scene;
	}

	public void setOnGroupVisibilityClickListener(OnGroupVisibilityClickListener listener) {
		this.visibilityListener = listener;
	}

	private Scene getScene() {
		return scene != null ? scene : ProjectManager.getInstance().getCurrentlyEditedScene();
	}

	@Override
	public CheckableViewHolder onCreateViewHolder(ViewGroup parent, @ViewType int viewType) {

		LayoutInflater inflater = LayoutInflater.from(parent.getContext());
		switch (viewType) {
			case BACKGROUND:
				backgroundView = inflater.inflate(R.layout.view_holder_background_sprite, parent, false);
				return new ExtendedViewHolder(backgroundView);
			case SPRITE_SINGLE:
				View view = inflater.inflate(R.layout.view_holder_with_checkbox, parent, false);
				return new ExtendedViewHolder(view);
			case SPRITE_GROUP:
				view = inflater.inflate(R.layout.view_holder_sprite_group, parent, false);
				return new ExtendedViewHolder(view);
			case SPRITE_GROUP_ITEM:
				view = inflater.inflate(R.layout.view_holder_sprite_group_item, parent, false);
				return new ExtendedViewHolder(view);
			default:
				throw new IllegalArgumentException(TAG + ": viewType was not defined correctly.");
		}
	}

	@Override
	public void onBindViewHolder(ExtendedViewHolder holder, int position) {
		Context context = holder.itemView.getContext();
		Sprite item = items.get(position);
		holder.title.setText(item.getName());

		applyIndentation(holder, position);

		if (holder.getItemViewType() == SPRITE_GROUP) {
			GroupSprite group = (GroupSprite) item;
			Drawable drawable = group.isCollapsed()
					? ResourcesCompat.getDrawable(context.getResources(), R.drawable.ic_play,
					context.getTheme())
					: ResourcesCompat.getDrawable(context.getResources(), R.drawable.ic_play_down,
					context.getTheme());
			holder.image.setImageDrawable(drawable);
			holder.checkBox.setVisibility(GONE);

			ImageButton eyeButton = holder.itemView.findViewById(R.id.group_visibility_button);
			if (eyeButton != null) {
				eyeButton.setImageResource(group.isGroupVisible()
						? R.drawable.ic_eye : R.drawable.ic_eye_off);
				eyeButton.setOnClickListener(v -> {
					if (visibilityListener != null) {
						visibilityListener.onGroupVisibilityClick(group);
					}
				});
			}
			return;
		}

		if (holder.getItemViewType() == BACKGROUND) {
			holder.itemView.setOnLongClickListener(null);
			holder.checkBox.setVisibility(GONE);
			return;
		}

		if (holder.getItemViewType() == SPRITE_GROUP_ITEM) {
			// Visibility of group items is decided solely by
			// GroupHierarchy.flattenVisible (descendants of collapsed groups
			// are not in this list at all). Never hide a row via layout
			// height here: the transient collapsed flag defaults to true
			// after conversion/XStream reload and used to make incorporated
			// objects disappear from the list.
			LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams
					.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			holder.itemView.setLayoutParams(params);
		}

		Bitmap lookData = null;
		if (!item.getLookList().isEmpty()) {
			lookData = item.getLookList().get(0).getThumbnailBitmap();
		}
		holder.image.setImageBitmap(lookData);

		if (showDetails) {
			holder.details.setText(String.format(Locale.getDefault(),
					context.getString(R.string.sprite_details),
					item.getNumberOfScripts() + item.getNumberOfBricks(),
					item.getLookList().size(),
					item.getSoundList().size()));
			holder.details.setVisibility(View.VISIBLE);
		} else {
			holder.details.setVisibility(GONE);
		}
	}

	private void applyIndentation(ExtendedViewHolder holder, int position) {
		View view = holder.itemView;
		int basePadding = view.getResources().getDimensionPixelSize(R.dimen.view_holder_padding);
		int endPadding = view.getResources().getDimensionPixelSize(R.dimen.view_holder_padding_small);
		int indentStep = view.getResources().getDimensionPixelSize(R.dimen.group_indent);
		int depth = position == 0 ? 0 : GroupHierarchy.getDepth(items, items.get(position));
		view.setPadding(basePadding + depth * indentStep, view.getPaddingTop(),
				endPadding, view.getPaddingBottom());
	}

	@Override
	public @ViewType int getItemViewType(int position) {
		if (position == 0) {
			return BACKGROUND;
		}
		if (items.get(position) instanceof GroupSprite) {
			return SPRITE_GROUP;
		}
		if (items.get(position) instanceof GroupItemSprite) {
			return SPRITE_GROUP_ITEM;
		}
		return SPRITE_SINGLE;
	}

	@Override
	public boolean onItemMove(int sourcePosition, int targetPosition) {
		// ItemTouchHelper may report NO_POSITION (-1) while a layout pass runs;
		// indexing items with it crashed the app. Guard every position.
		if (sourcePosition < 0 || targetPosition < 0
				|| sourcePosition >= items.size() || targetPosition >= items.size()) {
			return false;
		}
		if (sourcePosition == 0 || targetPosition == 0 || sourcePosition == targetPosition) {
			return false;
		}
		Sprite moved = items.get(sourcePosition);
		Sprite target = items.get(targetPosition);
		Scene currentScene = getScene();
		if (moved == null || target == null
				|| (currentScene != null && moved == currentScene.getBackgroundSprite())) {
			return false;
		}

		// Only remember the intended parent here. Reparenting (which converts
		// the sprite and rebuilds the visible list) while ItemTouchHelper is
		// still dragging invalidates the dragged row and crashes RecyclerView.
		// The reparent is applied on drop in applyPendingDragReparent().
		GroupSprite newParent;
		if (target instanceof GroupSprite) {
			// Dropping onto a group header enters that group, whether the
			// object comes from above or from below. (Continuing past the
			// header to a row outside the group still leaves the group,
			// because that row's parent then becomes the pending parent.)
			newParent = (GroupSprite) target;
		} else {
			newParent = GroupHierarchy.findParentGroup(items, target);
			if (newParent == null && targetPosition > 0) {
				// Releasing the object in the slot directly below a group
				// header means "into this group" — especially for an empty
				// group, whose header row is the only visible drop target.
				// Without this, the object silently stayed at root level.
				Sprite above = items.get(targetPosition - 1);
				if (above instanceof GroupSprite) {
					newParent = (GroupSprite) above;
				}
			}
		}
		pendingMovedSprite = moved;
		pendingNewParent = newParent;
		pendingReparentSet = true;

		return super.onItemMove(sourcePosition, targetPosition);
	}

	/**
	 * Applies the parent change requested during the last drag, once
	 * ItemTouchHelper has released the row. Must be followed by a tree
	 * refresh in the fragment. Safe to call when no drag happened.
	 */
	public void applyPendingDragReparent() {
		if (!pendingReparentSet || pendingMovedSprite == null) {
			pendingMovedSprite = null;
			pendingNewParent = null;
			pendingReparentSet = false;
			return;
		}
		Sprite moved = pendingMovedSprite;
		GroupSprite newParent = pendingNewParent;
		pendingMovedSprite = null;
		pendingNewParent = null;
		pendingReparentSet = false;

		Scene currentScene = getScene();
		if (currentScene == null) {
			return;
		}
		moved = GroupHierarchy.resolveInScene(currentScene, moved);
		if (moved == null || moved == currentScene.getBackgroundSprite()) {
			return;
		}
		boolean invalidTarget = newParent != null && (newParent == moved
				|| (moved instanceof GroupSprite
				&& GroupHierarchy.getDescendants(currentScene, (GroupSprite) moved).contains(newParent)));
		if (!invalidTarget) {
			Sprite effective = GroupHierarchy.reparent(currentScene, moved, newParent);
			if (effective != null && effective != moved) {
				for (int i = 0; i < items.size(); i++) {
					if (items.get(i) == moved) {
						items.set(i, effective);
						break;
					}
				}
			}
			if (newParent != null) {
				// A sprite dropped into a collapsed group must stay visible.
				newParent.setCollapsed(false);
				GroupHierarchy.reorderHierarchy(currentScene);
			}
			GroupHierarchy.applyVisualOrder(currentScene, new ArrayList<>(items));
			GroupHierarchy.refreshStageVisibility(currentScene);
		}
	}

	@Override
	public boolean setSelection(Sprite item, boolean selection) {
		if (items.indexOf(item) == 0) {
			throw new IllegalArgumentException("You should never select the Background Sprite for any ActionMode "
					+ "operation. Modifying it via ActionMode is not supported.");
		}

		return super.setSelection(item, selection);
	}

	@Override
	public void selectAll() {
		int backgroundIndex = 0;

		for (Sprite item : items) {
			if (items.indexOf(item) == backgroundIndex || item instanceof GroupSprite) {
				continue;
			}
			selectionManager.setSelectionTo(true, items.indexOf(item));
		}
		notifyDataSetChanged();
	}

	@Override
	public int getSelectableItemCount() {
		int backgroundCount = 1;
		int groupSpriteCount = 0;

		for (Sprite item : items) {
			if (item instanceof GroupSprite) {
				groupSpriteCount++;
			}
		}

		return items.size() - backgroundCount - groupSpriteCount;
	}

	public void setBackgroundVisible(int visible) {
		backgroundView.setVisibility(visible);
		if (visible == GONE) {
			backgroundView.getLayoutParams().height = 0;
		} else {
			backgroundView.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
		}
	}
}
