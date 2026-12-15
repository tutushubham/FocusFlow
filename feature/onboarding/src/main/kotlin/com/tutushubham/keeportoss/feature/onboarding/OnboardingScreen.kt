package com.tutushubham.keeportoss.feature.onboarding

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.tutushubham.keeportoss.core.ui.MaxWidthColumn
import kotlinx.coroutines.launch

private data class Page(
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
)

private val pages =
    listOf(
        Page(R.string.onboarding_albums_title, R.string.onboarding_albums_body),
        Page(R.string.onboarding_swipe_title, R.string.onboarding_swipe_body),
        Page(R.string.onboarding_review_title, R.string.onboarding_review_body),
    )

@Composable
fun OnboardingRoute(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val currentOnFinished by rememberUpdatedState(onFinished)
    LaunchedEffect(viewModel) {
        viewModel.finished.collect { currentOnFinished() }
    }
    OnboardingScreen(onFinish = viewModel::finish)
}

@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val last = pagerState.currentPage == pages.lastIndex

    MaxWidthColumn(
        modifier = Modifier.safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TextButton(onClick = onFinish, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.onboarding_skip))
        }
        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { index ->
            // Scrolls, so large text on a short screen is never cut off.
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(pages[index].title),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(pages[index].body),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
        Text(
            stringResource(R.string.onboarding_page, pagerState.currentPage + 1, pages.size),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(vertical = 16.dp),
        )
        Button(
            onClick = {
                if (last) {
                    onFinish()
                } else {
                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(stringResource(if (last) R.string.onboarding_start else R.string.onboarding_next))
        }
    }
}
