package com.tutushubham.keeportoss.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tutushubham.designsystem.EmptyState

/** Back, a one-line title, a [subtitle] that is read out when it changes, and what the screen adds at the end. */
@Composable
fun BackBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, enabled = backEnabled) {
            Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.ui_back))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        actions()
    }
}

/** A centred spinner that TalkBack reads as [label]. */
@Composable
fun Loading(
    label: String,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.semantics { contentDescription = label })
    }
}

@Composable
fun Failed(
    onRetry: () -> Unit,
    title: String = stringResource(R.string.ui_error_title),
    reason: String = stringResource(R.string.ui_error_reason),
) {
    EmptyState(title, reason) {
        Button(onClick = onRetry) { Text(stringResource(R.string.ui_retry)) }
    }
}

/** The one height of the app's action buttons; taller only when large text needs it. */
val ActionHeight = 56.dp

/** A button that fills its column, so buttons stacked together are the same size. */
fun Modifier.wideAction(): Modifier = fillMaxWidth().heightIn(min = ActionHeight)
