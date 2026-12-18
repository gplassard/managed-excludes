package com.github.gplassard.managedexcludes.intention

import com.github.gplassard.managedexcludes.Constants
import com.github.gplassard.managedexcludes.dialog.DebugDialog
import com.intellij.codeInsight.intention.IntentionAction
import com.intellij.codeInsight.intention.LowPriorityAction
import com.intellij.codeInspection.util.IntentionFamilyName
import com.intellij.codeInspection.util.IntentionName
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile

class DebugIntention : IntentionAction, LowPriorityAction {

    override fun getText(): @IntentionName String {
        return "Debug managed excludes"
    }

    override fun isAvailable(
        project: Project,
        editor: Editor?,
        file: PsiFile?
    ): Boolean {
        return file != null && (
                file.name.endsWith(Constants.BAZELPROJECT_FILE_EXTENSION)
                        || file.name == Constants.EXCLUDE_FILE_NAME
                        || Constants.BAZEL_WORKSPACE_FILE_NAMES.contains(file.name)
                )
    }

    override fun invoke(
        project: Project,
        editor: Editor?,
        file: PsiFile?
    ) {
        DebugDialog.show(project)
    }

    override fun startInWriteAction(): Boolean {
        return false
    }

    override fun getFamilyName(): @IntentionFamilyName String {
        return "Debug managed excludes"
    }
}
