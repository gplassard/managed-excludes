package com.github.gplassard.managedexcludes.startup

import com.github.gplassard.managedexcludes.services.WorktreeExcludeService
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity

/**
 * Checks the exclusion list of the main git checkout when the project is opened from a linked worktree;
 * see [WorktreeExcludeService]. The list is otherwise only re-checked on manual refresh.
 */
class WorktreeExclusionsStartupActivity : ProjectActivity {
    override suspend fun execute(project: Project) {
        project.service<WorktreeExcludeService>().refresh()
    }
}
