package com.github.gplassard.managedexcludes.rpc

import kotlinx.serialization.Serializable

@Serializable
data class WorktreeExclusionsDebugDto(
    val isWorktree: Boolean,
    val mainCheckoutDir: String?,
    val active: Boolean,
    val disabledForWorktree: Boolean,
    val disabledForAllWorktrees: Boolean,
    val usesManagedExcludesFiles: Boolean,
    val hasMainCheckoutProjectState: Boolean,
    val scannedSystemDirs: Set<String>,
    val externalStorageDirs: Set<String>,
    val localModuleFiles: Set<String>,
    val mainCheckoutExcludedFolders: Set<String>,
    val inheritedExcludedPaths: Set<String>,
)
