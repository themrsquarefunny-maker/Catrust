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
package org.catrobat.catroid.ui.recyclerview.fragment

import android.annotation.SuppressLint
import android.app.Activity
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.preference.PreferenceManager
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.annotation.PluralsRes
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.common.Constants
import org.catrobat.catroid.common.Constants.TMP_IMAGE_FILE_NAME
import org.catrobat.catroid.common.SharedPreferenceKeys
import org.catrobat.catroid.content.GroupHierarchy
import org.catrobat.catroid.content.GroupSprite
import org.catrobat.catroid.content.Scene
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.io.StorageOperations
import org.catrobat.catroid.merge.ImportProjectHelper
import org.catrobat.catroid.stage.StageActivity
import org.catrobat.catroid.ui.ProjectListActivity
import org.catrobat.catroid.ui.ProjectListActivity.Companion.IMPORT_LOCAL_INTENT
import org.catrobat.catroid.ui.SpriteActivity
import org.catrobat.catroid.ui.UiUtils
import org.catrobat.catroid.ui.controller.BackpackListManager
import org.catrobat.catroid.ui.recyclerview.adapter.MultiViewSpriteAdapter
import org.catrobat.catroid.ui.recyclerview.adapter.draganddrop.TouchHelperAdapterInterface
import org.catrobat.catroid.ui.recyclerview.adapter.draganddrop.TouchHelperCallback
import org.catrobat.catroid.ui.recyclerview.adapter.multiselection.MultiSelectionManager
import org.catrobat.catroid.ui.recyclerview.backpack.BackpackActivity
import org.catrobat.catroid.ui.recyclerview.controller.SpriteController
import org.catrobat.catroid.ui.recyclerview.dialog.TextInputDialog
import org.catrobat.catroid.ui.recyclerview.dialog.textwatcher.DuplicateInputTextWatcher
import org.catrobat.catroid.ui.recyclerview.util.UniqueNameProvider
import org.catrobat.catroid.ui.recyclerview.viewholder.CheckableViewHolder
import org.catrobat.catroid.utils.SnackbarUtil
import org.catrobat.catroid.utils.ToastUtil
import org.koin.android.ext.android.inject
import java.io.File
import java.io.IOException

@SuppressLint("NotifyDataSetChanged")
class SpriteListFragment : RecyclerViewFragment<Sprite?>() {
    private val spriteController = SpriteController()
    private val projectManager: ProjectManager by inject()

    private var currentSprite: Sprite? = null
    private lateinit var currentScene: Scene
    private var adapterReady = false

    internal inner class MultiViewTouchHelperCallback(adapterInterface: TouchHelperAdapterInterface?) :
        TouchHelperCallback(adapterInterface) {

        override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(viewHolder, actionState)
            if (actionState == ItemTouchHelper.ACTION_STATE_IDLE) {
                (adapter as? MultiViewSpriteAdapter)?.applyPendingDragReparent()
                refreshTree()
            }
        }
    }

    public override fun shouldShowEmptyView() = adapter.itemCount == 1

    override fun onResume() {
        initializeAdapter()
        super.onResume()
        SnackbarUtil.showHintSnackbar(requireActivity(), R.string.hint_objects)
        val currentProject = projectManager.currentProject
        val title: String = if (currentProject.sceneList.size < 2) {
            currentProject.name
        } else {
            currentProject.name + ": " + currentScene.name
        }
        PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()
            .putBoolean(SharedPreferenceKeys.INDEXING_VARIABLE_PREFERENCE_KEY, false).apply()
        (requireActivity() as AppCompatActivity).supportActionBar?.title = title
    }

    override fun onAdapterReady() {
        super.onAdapterReady()
        val callback: ItemTouchHelper.Callback = MultiViewTouchHelperCallback(adapter)
        touchHelper = ItemTouchHelper(callback)
        touchHelper.attachToRecyclerView(recyclerView)
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        super.onPrepareOptionsMenu(menu)
        menu.findItem(R.id.new_group).isVisible = true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        this.itemCountThreshold = 2
        when (item.itemId) {
            R.id.new_group -> showNewGroupDialog()
            else -> handleSelectedOptionItem(item)
        }
        return true
    }

    private fun handleSelectedOptionItem(item: MenuItem) {
        if (adapter.items.size == 1) {
            ToastUtil.showError(activity, R.string.am_empty_list)
            resetActionModeParameters()
        } else {
            super.onOptionsItemSelected(item)
        }
    }

    fun showNewGroupDialog(parent: GroupSprite? = null) {
        val builder = TextInputDialog.Builder(requireContext())
        val uniqueNameProvider = UniqueNameProvider()
        builder.setHint(getString(R.string.sprite_group_name_label))
            .setTextWatcher(DuplicateInputTextWatcher<Sprite>(currentScene.spriteList)).setText(
                uniqueNameProvider.getUniqueNameInNameables(
                    getString(R.string.default_group_name), currentScene.spriteList
                )
            ).setPositiveButton(getString(R.string.ok)) { _: DialogInterface?, textInput: String? ->
                val group = GroupSprite(textInput)
                if (parent != null) {
                    group.parentGroupId = GroupHierarchy.getGroupId(parent)
                    parent.setCollapsed(false)
                }
                currentScene.addSprite(group)
                GroupHierarchy.reorderHierarchy(currentScene)
                refreshTree()
            }
        builder.setTitle(
            if (parent == null) R.string.new_group else R.string.group_add_subgroup
        ).setNegativeButton(R.string.cancel, null).show()
    }

    override fun initializeAdapter() {
        sharedPreferenceDetailsKey = SharedPreferenceKeys.SHOW_DETAILS_SPRITES_PREFERENCE_KEY
        currentScene = projectManager.currentlyEditedScene
        currentScene.checkForInvisibleSprites()
        GroupHierarchy.reorderHierarchy(currentScene)
        adapter = MultiViewSpriteAdapter(GroupHierarchy.flattenVisible(currentScene), currentScene)
        (adapter as MultiViewSpriteAdapter).setOnGroupVisibilityClickListener { group ->
            GroupHierarchy.setGroupVisible(currentScene, group, !group.isGroupVisible())
            refreshTree()
        }
        emptyView.setText(R.string.fragment_sprite_text_description)
        onAdapterReady()
        adapterReady = true
    }

    /**
     * The adapter displays a flattened copy of the scene list (groups expanded
     * depth-first), not the scene list itself. Notifying the adapter alone
     * therefore never shows sprites that were just added to the scene (new
     * object dialog, backpack, imports): they only appeared after leaving and
     * re-entering this screen. Rebuild the flattened tree instead.
     */
    override fun notifyDataSetChanged() {
        if (adapterReady) {
            refreshTree()
        } else {
            super.notifyDataSetChanged()
        }
    }

    private fun refreshTree() {
        currentScene.checkForInvisibleSprites()
        GroupHierarchy.reorderHierarchy(currentScene)
        adapter.items.clear()
        adapter.items.addAll(GroupHierarchy.flattenVisible(currentScene))
        adapter.notifyDataSetChanged()
    }

    override fun packItems(selectedItems: List<Sprite?>) {
        setShowProgressBar(true)
        var packedItemCnt = 0
        for (item in GroupHierarchy.filterTopLevelSelected(
            currentScene, selectedItems.filterNotNull()
        )) {
            try {
                BackpackListManager.getInstance().sprites.add(spriteController.pack(item))
                BackpackListManager.getInstance().saveBackpack()
                packedItemCnt++
            } catch (e: IOException) {
                Log.e(TAG, Log.getStackTraceString(e))
            }
        }
        if (packedItemCnt > 0) {
            ToastUtil.showSuccess(
                requireContext(), resources.getQuantityString(
                    R.plurals.packed_sprites, packedItemCnt, packedItemCnt
                )
            )
            switchToBackpack()
        }
        finishActionMode()
    }

    override fun isBackpackEmpty() = BackpackListManager.getInstance().sprites.isEmpty()

    override fun switchToBackpack() {
        val intent = Intent(requireContext(), BackpackActivity::class.java)
        intent.putExtra(BackpackActivity.EXTRA_FRAGMENT_POSITION, BackpackActivity.FRAGMENT_SPRITES)
        startActivity(intent)
    }

    override fun copyItems(selectedItems: List<Sprite?>) {
        setShowProgressBar(true)
        val currentProject = projectManager.currentProject
        var copiedItemCnt = 0
        for (item in GroupHierarchy.filterTopLevelSelected(
            currentScene, selectedItems.filterNotNull()
        )) {
            try {
                for (copy in spriteController.copySubtree(item, currentProject, currentScene, currentScene)) {
                    currentScene.addSprite(copy)
                }
                copiedItemCnt++
            } catch (e: IOException) {
                Log.e(TAG, Log.getStackTraceString(e))
            }
        }
        GroupHierarchy.reorderHierarchy(currentScene)
        refreshTree()
        if (copiedItemCnt > 0) {
            ToastUtil.showSuccess(
                requireContext(), resources.getQuantityString(
                    R.plurals.copied_sprites, copiedItemCnt, copiedItemCnt
                )
            )
        }
        finishActionMode()
    }

    @PluralsRes
    override fun getDeleteAlertTitleId() = R.plurals.delete_sprites

    override fun deleteItems(selectedItems: List<Sprite?>) {
        setShowProgressBar(true)
        var deletedItemsCount = 0
        for (item in selectedItems) {
            if (item is GroupSprite) {
                GroupHierarchy.removeGroupKeepChildren(currentScene, item)
            } else {
                spriteController.delete(item)
                currentScene.removeSprite(item)
            }
            deletedItemsCount++
        }
        refreshTree()
        ToastUtil.showSuccess(
            requireContext(), resources.getQuantityString(
                R.plurals.deleted_sprites, deletedItemsCount, deletedItemsCount
            )
        )
        finishActionMode()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != IMPORT_OBJECT_REQUEST_CODE || resultCode != Activity.RESULT_OK) {
            return
        }
        importSpritesFromIntent(data)
    }

    private fun importSpritesFromIntent(data: Intent?) {
        if (data?.hasExtra(IMPORT_LOCAL_INTENT) == true) {
            importSpriteFromUri(Uri.fromFile(File(data.getStringExtra(IMPORT_LOCAL_INTENT))))
        }
    }

    private fun importSpriteFromUri(uri: Uri) {
        val resolvedFileName =
            StorageOperations.resolveFileName(requireActivity().contentResolver, uri)
        val lookFileName: String
        val useDefaultSpriteName =
            resolvedFileName == null || StorageOperations.getSanitizedFileName(resolvedFileName) == TMP_IMAGE_FILE_NAME
        if (useDefaultSpriteName) {
            lookFileName = getString(R.string.default_sprite_name) + Constants.CATROBAT_EXTENSION
        } else {
            lookFileName = resolvedFileName
        }
        val importProjectHelper = ImportProjectHelper(
            lookFileName, currentScene, requireActivity()
        )
        if (!importProjectHelper.checkForConflicts()) {
            return
        }
        if (currentSprite is GroupSprite) {
            val group = currentSprite as GroupSprite
            val imported = importProjectHelper.addObjectDataToNewSprite(null)
            if (imported != null) {
                // Scene.addSprite silently ignores a sprite whose name
                // already exists (Sprite.equals compares names only), which
                // made "add object to group" lose the imported object.
                var uniqueName = imported.name
                var suffix = 1
                val existingNames = currentScene.spriteList.map { it.name }.toSet()
                while (uniqueName in existingNames) {
                    suffix++
                    uniqueName = "${imported.name} $suffix"
                }
                if (uniqueName != imported.name) {
                    imported.rename(uniqueName)
                }
                currentScene.addSprite(imported)
                GroupHierarchy.reparent(currentScene, imported, group)
                group.setCollapsed(false)
            }
            currentSprite = null
            refreshTree()
        } else if (currentSprite != null) {
            importProjectHelper.addObjectDataToNewSprite(currentSprite)
            refreshTree()
        } else {
            importProjectHelper.rejectImportDialog(null)
        }
    }

    private fun addFromLocalProject(item: Sprite?) {
        currentSprite = item
        val intent = Intent(requireContext(), ProjectListActivity::class.java)
        intent.putExtra(
            IMPORT_LOCAL_INTENT, getString(R.string.import_sprite_from_project_launcher)
        )
        startActivityForResult(intent, IMPORT_OBJECT_REQUEST_CODE)
    }

    override fun getRenameDialogTitle() = R.string.rename_sprite_dialog

    override fun getRenameDialogHint() = R.string.sprite_name_label

    override fun renameItem(item: Sprite?, name: String) {
        item?.rename(name)
        refreshTree()
        finishActionMode()
    }

    override fun onItemClick(item: Sprite?, selectionManager: MultiSelectionManager?) {
        if (item is GroupSprite) {
            item.isCollapsed = !item.isCollapsed
            refreshTree()
        } else {
            when (actionModeType) {
                RENAME -> {
                    super.onItemClick(item, null)
                    return
                }
                NONE -> {
                    projectManager.currentSprite = item
                    val intent = Intent(requireContext(), SpriteActivity::class.java)
                    intent.putExtra(
                        SpriteActivity.EXTRA_FRAGMENT_POSITION, SpriteActivity.FRAGMENT_SCRIPTS
                    )
                    startActivity(intent)
                }
                else -> super.onItemClick(item, selectionManager)
            }
        }
    }

    override fun onItemLongClick(item: Sprite?, holder: CheckableViewHolder) {
        super.onItemLongClick(item, holder)
    }

    private fun openGroupScripts(group: GroupSprite) {
        projectManager.currentSprite = group
        val intent = Intent(requireContext(), SpriteActivity::class.java)
        intent.putExtra(SpriteActivity.EXTRA_FRAGMENT_POSITION, SpriteActivity.FRAGMENT_SCRIPTS)
        startActivity(intent)
    }

    private fun runGroupScripts(group: GroupSprite, start: Boolean) {
        val stageListener = StageActivity.stageListener
        if (stageListener == null) {
            ToastUtil.showError(activity, R.string.group_scripts_stage_required)
            return
        }
        val stageSprites = stageListener.spritesFromStage
        val stageGroup = stageSprites.filterIsInstance<GroupSprite>()
            .firstOrNull { it.groupId == GroupHierarchy.getGroupId(group) }
        if (stageGroup == null) {
            ToastUtil.showError(activity, R.string.group_scripts_stage_required)
            return
        }
        if (start) {
            stageGroup.startSubtreeScripts(currentScene)
        } else {
            stageGroup.stopSubtreeScripts(currentScene)
        }
    }

    override fun onSettingsClick(item: Sprite?, view: View) {
        val itemList = mutableListOf<Sprite?>(item)
        if (item is GroupSprite) {
            val hiddenMenuOptionIds = mutableListOf<Int>(
                R.id.new_group, R.id.project_options, R.id.new_scene, R.id.show_details,
                R.id.edit, R.id.pin_to_home_screen, R.id.backpack, R.id.copy, R.id.from_local
            )
            val popupMenu = UiUtils.createSettingsPopUpMenu(
                view, requireContext(), R.menu.menu_project_activity, hiddenMenuOptionIds.toIntArray()
            )
            popupMenu.setOnMenuItemClickListener { menuItem ->
                when (menuItem.itemId) {
                    R.id.delete -> deleteItems(itemList)
                    R.id.rename -> showRenameDialog(item)
                    R.id.group_add_subgroup -> showNewGroupDialog(item)
                    R.id.group_add_object -> addFromLocalProject(item)
                    R.id.group_edit_scripts -> openGroupScripts(item)
                    R.id.group_run_scripts -> runGroupScripts(item, true)
                    R.id.group_stop_scripts -> runGroupScripts(item, false)
                    R.id.group_toggle_visibility -> {
                        GroupHierarchy.setGroupVisible(currentScene, item, !item.isGroupVisible)
                        refreshTree()
                    }
                    R.id.group_toggle_scoped_broadcasts -> {
                        item.isScopedBroadcasts = !item.isScopedBroadcasts
                        ToastUtil.showSuccess(
                            requireContext(),
                            if (item.isScopedBroadcasts) R.string.group_scoped_broadcasts_on
                            else R.string.group_scoped_broadcasts_off
                        )
                    }
                }
                true
            }
            popupMenu.show()
            return
        }

        val hiddenMenuOptionIds = mutableListOf<Int>(
            R.id.new_group, R.id.project_options, R.id.new_scene, R.id.show_details, R.id.edit,
            R.id.pin_to_home_screen, R.id.group_add_subgroup, R.id.group_add_object,
            R.id.group_edit_scripts, R.id.group_run_scripts, R.id.group_stop_scripts,
            R.id.group_toggle_visibility, R.id.group_toggle_scoped_broadcasts
        )
        val popupMenu = UiUtils.createSettingsPopUpMenu(
            view, requireContext(), R.menu.menu_project_activity, hiddenMenuOptionIds.toIntArray()
        )
        popupMenu.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.backpack -> packItems(itemList)
                R.id.copy -> copyItems(itemList)
                R.id.delete -> deleteItems(itemList)
                R.id.rename -> showRenameDialog(item)
                R.id.from_local -> addFromLocalProject(item)
            }
            true
        }
        popupMenu.menu.findItem(R.id.backpack).setTitle(R.string.pack)
        popupMenu.menu.removeItem(R.id.from_local)
        popupMenu.show()
    }

    val isSingleVisibleSprite: Boolean
        get() = adapter.items.size == 2 && adapter.items[1] !is GroupSprite

    companion object {
        val TAG: String = SpriteListFragment::class.java.simpleName
        const val IMPORT_OBJECT_REQUEST_CODE = 0
    }
}
