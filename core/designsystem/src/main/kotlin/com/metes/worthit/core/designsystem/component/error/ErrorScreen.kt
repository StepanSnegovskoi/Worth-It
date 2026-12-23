package com.metes.worthit.core.designsystem.component.error

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.metes.worthit.core.designsystem.R
import com.metes.worthit.core.designsystem.component.button.WorthItTextButton
import com.metes.worthit.core.designsystem.component.text.WorthItText

@Composable
fun ErrorScreen(message: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WorthItText(text = message)
        WorthItTextButton(text = stringResource(R.string.back), onClick = onClick)
    }
}
