package com.aaronchancey.poker.presentation.navigation

import androidx.navigation3.runtime.NavMetadataKey

object WindowKey : NavMetadataKey<WindowSpec>

data class WindowSpec(val title: String, val route: NavRoute, val onClose: (() -> Unit)? = null)
