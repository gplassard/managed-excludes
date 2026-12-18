package com.github.gplassard.managedexcludes.editor

import com.github.gplassard.managedexcludes.CoroutineScopeHolder
import com.github.gplassard.managedexcludes.MyBundle
import com.github.gplassard.managedexcludes.helpers.PluginNotifications
import com.github.gplassard.managedexcludes.rpc.ManagedExcludesApi
import com.intellij.openapi.application.EDT
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.platform.project.ProjectId
import com.intellij.platform.project.projectId
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import com.intellij.ui.EditorNotifications
import fleet.rpc.client.UnresolvedServiceException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.function.Function
import javax.swing.JComponent

/**
 * Small banner shown at the top of the file view when the project is opened from a linked git worktree and the
 * excluded paths of the main checkout are being inherited.
 */
class WorktreeExcludeBanner : EditorNotificationProvider, DumbAware {

    companion object {
        private val LOG = logger<WorktreeExcludeBanner>()
    }

    override fun collectNotificationData(project: Project, vf: VirtualFile): Function<in FileEditor, out JComponent?> {
        val scope = CoroutineScopeHolder.getInstance(project).getScope()
        val uiState = project.getService(WorktreeExclusionsUiState::class.java)
        return Function {
            val info = uiState.info
            if (info == null || !info.active) {
                uiState.ensureLoaded(scope)
                return@Function null
            }
            val panel = EditorNotificationPanel()
            panel.text(MyBundle.message("banner.worktree.exclusions", info.inheritedExcludedPathsCount))
            panel.createActionLabel(
                MyBundle.message("banner.worktree.exclusions.action.disable.worktree"),
                {
                    runAction(project, scope, uiState) { api, pid -> api.disableWorktreeExclusionsForWorktree(pid) }
                },
                true
            )
            panel.createActionLabel(
                MyBundle.message("banner.worktree.exclusions.action.disable.all"),
                {
                    runAction(project, scope, uiState) { api, pid -> api.disableWorktreeExclusionsForAllWorktrees(pid) }
                },
                true
            )
            panel.createActionLabel(
                MyBundle.message("banner.worktree.exclusions.action.refresh"),
                {
                    runAction(project, scope, uiState) { api, pid -> api.refreshWorktreeExclusions(pid) }
                },
                true
            )
            panel
        }
    }

    private fun runAction(
        project: Project,
        scope: CoroutineScope,
        uiState: WorktreeExclusionsUiState,
        action: suspend (ManagedExcludesApi, ProjectId) -> Unit,
    ) {
        scope.launch(Dispatchers.EDT) {
            try {
                val api = ManagedExcludesApi.getInstance()
                action(api, project.projectId())
            } catch (e: UnresolvedServiceException) {
                LOG.warn("managed-excludes backend not available", e)
                PluginNotifications.notifyError(project, MyBundle.message("banner.backend.unavailable"))
            }
            uiState.reload()
            EditorNotifications.getInstance(project).updateAllNotifications()
        }
    }
}
