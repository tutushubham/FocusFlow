package com.tutushubham.keeportoss.feature.albums

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tutushubham.keeportoss.core.ui.MaxWidthColumn
import io.github.tutushubham.designsystem.EmptyState

@Composable
fun AlbumsScreen(onOpenSettings: () -> Unit) {
    MaxWidthColumn(Modifier.safeDrawingPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.albums_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            TextButton(onClick = onOpenSettings) {
                Text(stringResource(R.string.albums_settings))
            }
        }
        EmptyState(
            title = stringResource(R.string.albums_empty_title),
            reason = stringResource(R.string.albums_empty_reason),
        )
    }
}
