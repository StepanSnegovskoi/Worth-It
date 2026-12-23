package com.metes.worthit.core.designsystem.snackbar

import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.metes.worthit.core.designsystem.theme.AppTheme

@Composable
fun WorthItSnackbar(
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    containerColor: Color = AppTheme.colorScheme.surface,
    contentColor: Color = AppTheme.colorScheme.onSurface,
) {
    SnackbarHost(
        hostState = snackbarHostState,
        modifier = modifier,
        snackbar = {
            Snackbar(
                snackbarData = it,
                containerColor = containerColor,
                contentColor = contentColor,
            )
        },
    )
}
