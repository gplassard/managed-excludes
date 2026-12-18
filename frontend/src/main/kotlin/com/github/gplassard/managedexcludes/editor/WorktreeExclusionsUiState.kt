package com.github.gplassard.managedexcludes.editor

import com.github.gplassard.managedexcludes.rpc.ManagedExcludesApi
import com.github.gplassard.managedexcludes.rpc.WorktreeExclusionsInfoDto
import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.Service.Level
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.platform.project.projectId
import com.intellij.ui.EditorNotifications
import fleet.rpc.client.UnresolvedServiceException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean


@Service(Level.PROJECT)
class WorktreeExclusionsUiState(val project: Project) {

    private val LOG = logger<WorktreeExclusionsUiState>()

    @Volatile
    var info: WorktreeExclusionsInfoDto? = null
        private set

    private val loading = AtomicBoolean()

    fun ensureLoaded(scope: CoroutineScope) {
        if (info != null || !loading.compareAndSet(false, true)) return
        scope.launch(Dispatchers.EDT) {
            try {
                info = ManagedExcludesApi.getInstance().getWorktreeExclusionsInfo(project.projectId())
            } catch (e: UnresolvedServiceException) {
                LOG.warn("managed-excludes backend not available, is the plugin installed on the remote host?", e)
            } finally {
                loading.set(false)
            }
            EditorNotifications.getInstance(project).updateAllNotifications()
        }
    }

    suspend fun reload() {
        try {
            info = ManagedExcludesApi.getInstance().getWorktreeExclusionsInfo(project.projectId())
        } catch (e: UnresolvedServiceException) {
            LOG.warn("managed-excludes backend not available, is the plugin installed on the remote host?", e)
        }
    }
}
