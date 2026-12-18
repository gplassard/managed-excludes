package com.github.gplassard.managedexcludes.rpc

import kotlinx.serialization.Serializable

@Serializable
data class WorktreeExclusionsInfoDto(
    val active: Boolean,
    val inheritedExcludedPathsCount: Int,
)
