package com.zirakusa.grabadora.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.zirakusa.familia.LocalFamiliaApp
import com.zirakusa.familia.LocalFamiliaColors
import com.zirakusa.familia.R
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.familia.hub.HubOff

/**
 * Said once: the connection with Arka went off by itself (this update, its days ended, the clock changed), and why. The
 * module says it only in apps with «Modo MCP», which Grabadora doesn’t have.
 */
@Composable fun HubTold() {
    val reason = when (HubIpc.notice) {
        HubOff.UPDATED -> R.string.familia_hub_why_updated
        HubOff.EXPIRED -> R.string.familia_hub_why_expired
        HubOff.CLOCK -> R.string.familia_hub_why_clock
        else -> return
    }
    val c = LocalFamiliaColors.current
    AlertDialog(HubIpc::seen, confirmButton = { TextButton(HubIpc::seen) { Text(stringResource(R.string.familia_hub_notice_ok), color = c.accentText) } },
        title = { Text(stringResource(R.string.familia_hub_notice, LocalFamiliaApp.current.name)) },
        text = { Text(stringResource(reason) + "\n\n" + stringResource(R.string.familia_hub_notice_where)) },
        containerColor = c.card, titleContentColor = c.text, textContentColor = c.text)
}
