package com.github.gplassard.managedexcludes.startup

import com.github.gplassard.managedexcludes.services.WorktreeExcludeService
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity

/** Checks the excluded folders of the main git checkout on project opening. */
class WorktreeExclusionsStartupActivity : ProjectActivity {
    override suspend fun execute(project: Project) {
        project.service<WorktreeExcludeService>().refresh()
    }
}
