package com.github.gplassard.managedexcludes.services.config

import com.github.gplassard.managedexcludes.services.WorktreeExcludeService
import com.github.gplassard.managedexcludes.settings.PluginSettings
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile

@Service(Service.Level.PROJECT)
class ConfigService {

    suspend fun loadExcludeConfig(project: Project): Set<VirtualFile> {
        val settings = project.service<PluginSettings>()
        val managedExcludesConfigService = project.service<ManagedExcludesConfigService>()
        val bazelProjectConfigService = project.service<BazelProjectConfigService>()
        val bazelWorkspacesConfigService = project.service<BazelWorkspacesConfigService>()
        val worktreeExcludeService = project.service<WorktreeExcludeService>()

        val bazelProjectsExcluded = settings.state.resolveTrackedBazelProjects(project)
            .flatMap { bazelProjectConfigService.loadExcludeConfig(project, it) }
            .toSet()

        val bazelWorkspaceExcluded = bazelWorkspacesConfigService.loadExcludeConfig(project, settings.state.resolveExcludedBazelWorkspaces(project))

        val managedExcludeExcluded = managedExcludesConfigService.loadExcludeConfig(project)

        val worktreeInheritedExcluded = worktreeExcludeService.getInheritedExcludedPaths()

        return bazelProjectsExcluded
            .plus(bazelWorkspaceExcluded)
            .plus(managedExcludeExcluded)
            .plus(worktreeInheritedExcluded)
            .also { thisLogger().info("Aggregation done, there is a total of ${it.size} distinct paths to exclude") }
    }
}
