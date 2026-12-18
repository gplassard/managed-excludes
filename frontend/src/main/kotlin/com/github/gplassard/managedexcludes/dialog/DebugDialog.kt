package com.github.gplassard.managedexcludes.dialog

import com.github.gplassard.managedexcludes.CoroutineScopeHolder
import com.github.gplassard.managedexcludes.MyBundle
import com.github.gplassard.managedexcludes.helpers.PluginNotifications
import com.github.gplassard.managedexcludes.rpc.DebugInfoDto
import com.github.gplassard.managedexcludes.rpc.ManagedExcludesApi
import com.intellij.openapi.application.EDT
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.platform.project.projectId
import com.intellij.ui.dsl.builder.panel
import fleet.rpc.client.UnresolvedServiceException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.awt.Dimension
import javax.swing.JComponent

class DebugDialog(
    project: Project,
    private val debugInfo: DebugInfoDto,
) : DialogWrapper(project, null, true, IdeModalityType.MODELESS, false) {

    companion object {
        private val LOG = logger<DebugDialog>()

        /** Fetches the debug info from the backend and opens the dialog. */
        fun show(project: Project) {
            val scope = CoroutineScopeHolder.getInstance(project).getScope()
            scope.launch(Dispatchers.EDT) {
                try {
                    val api = ManagedExcludesApi.getInstance()
                    val debugInfo = api.getDebugInfo(project.projectId())
                    DebugDialog(project, debugInfo).show()
                } catch (e: UnresolvedServiceException) {
                    LOG.warn("managed-excludes backend not available", e)
                    PluginNotifications.notifyError(project, MyBundle.message("banner.backend.unavailable"))
                }
            }
        }
    }
    init {
        init()
        title = "Debug Managed Excludes"
    }

    override fun createCenterPanel(): JComponent {
        return panel {
            group("Project") {
                row {
                    label("name: ${debugInfo.projectName}")
                }
                row {
                    label("isDefault: ${debugInfo.isDefault}")
                }
                row {
                    label("isDirectoryBased: ${debugInfo.isDirectoryBased}")
                }
                row {
                    label("basePath: ${debugInfo.projectBasePath}")
                }
                row {
                    label("baseDirectories: ${debugInfo.baseDirectories.joinToString(", ")}")
                }
                row {
                    label("workspaceFile: ${debugInfo.workspaceFile}")
                }
                row {
                    label("projectFilePath: ${debugInfo.projectFilePath}")
                }
                row {
                    label("mainCheckoutSettingsFile: ${debugInfo.mainCheckoutSettingsFile}")
                }
            }
            group("Tracked Projects:") {
                for (p in debugInfo.trackedBazelProjects) {
                    row {
                        label(p)
                    }
                }
            }
            group("Resolved Tracked Projects:") {
                for (p in debugInfo.resolvedTrackedProjects) {
                    row {
                        label(p)
                    }
                }
            }
            group("Excluded Bazel Workspaces:") {
                for (p in debugInfo.excludedBazelWorkspaces) {
                    row {
                        label(p)
                    }
                }
            }
            group("Resolved Excluded Bazel Workspaces:") {
                for (p in debugInfo.resolvedExcludedWorkspaces) {
                    row {
                        label(p)
                    }
                }
            }
            group("Excluded Paths:") {
                for (p in debugInfo.excludedPaths) {
                    row {
                        label(p)
                    }
                }
            }
            group("Resolved Excluded Paths:") {
                for (p in debugInfo.resolvedExcludedPaths) {
                    row {
                        label(p)
                    }
                }
            }
            group("Excluded From Config:") {
                for (p in debugInfo.excludedFromConfig) {
                    row {
                        label(p)
                    }
                }
            }
            val worktree = debugInfo.worktreeExclusions
            group("Worktree Exclusion Inheritance:") {
                row {
                    label("isWorktree: ${worktree.isWorktree}")
                }
                row {
                    label("mainCheckoutDir: ${worktree.mainCheckoutDir}")
                }
                row {
                    label("active: ${worktree.active}")
                }
                row {
                    label("disabledForWorktree: ${worktree.disabledForWorktree}")
                }
                row {
                    label("disabledForAllWorktrees: ${worktree.disabledForAllWorktrees}")
                }
                row {
                    label("usesManagedExcludesFiles: ${worktree.usesManagedExcludesFiles}")
                }
                row {
                    label("hasMainCheckoutProjectState: ${worktree.hasMainCheckoutProjectState}")
                }
                for (p in worktree.scannedSystemDirs) {
                    row {
                        label("scannedSystemDir: $p")
                    }
                }
                for (p in worktree.externalStorageDirs) {
                    row {
                        label("externalStorageDir: $p")
                    }
                }
                for (p in worktree.localModuleFiles) {
                    row {
                        label("moduleFile: $p")
                    }
                }
                for (p in worktree.mainCheckoutExcludedFolders) {
                    row {
                        label("mainCheckoutExcludedFolder: $p")
                    }
                }
                for (p in worktree.inheritedExcludedPaths) {
                    row {
                        label("inheritedExcludedPath: $p")
                    }
                }
            }
        }.apply {
            minimumSize = Dimension(400, 300)
        }
    }
}
