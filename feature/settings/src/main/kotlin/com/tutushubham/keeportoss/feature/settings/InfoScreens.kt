package com.tutushubham.keeportoss.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import com.tutushubham.keeportoss.core.ui.BackBar
import com.tutushubham.keeportoss.core.ui.MaxWidthColumn
import io.github.tutushubham.feature.HelpEntry
import io.github.tutushubham.settings.AboutContact
import io.github.tutushubham.settings.AboutInfo
import io.github.tutushubham.settings.AboutScreen
import io.github.tutushubham.settings.HelpDetail
import io.github.tutushubham.settings.HelpList
import io.github.tutushubham.settings.HelpTopic
import io.github.tutushubham.settings.License
import io.github.tutushubham.settings.SettingsRow

private const val DOCS = "https://github.com/tutushubham/FocusFlow/blob/main/docs/"
internal const val PRIVACY_POLICY_URL = DOCS + "privacy-policy.md"
internal const val TERMS_URL = DOCS + "terms.md"
internal const val ISSUES_URL = "https://github.com/tutushubham/FocusFlow/issues"

private fun topic(
    id: String,
    title: Int,
    vararg entries: Pair<Int, Int>,
) = HelpTopic(id, title, entries.map { HelpEntry(it.first, it.second) })

internal val helpTopics =
    listOf(
        topic(
            "swiping",
            R.string.help_swiping,
            R.string.help_swipe_q to R.string.help_swipe_a,
            R.string.help_undo_q to R.string.help_undo_a,
            R.string.help_resume_q to R.string.help_resume_a,
            R.string.help_video_q to R.string.help_video_a,
        ),
        topic(
            "removing",
            R.string.help_removing,
            R.string.help_when_q to R.string.help_when_a,
            R.string.help_restore_q to R.string.help_restore_a,
            R.string.help_space_q to R.string.help_space_a,
            R.string.help_all_q to R.string.help_all_a,
        ),
        topic(
            "access",
            R.string.help_access,
            R.string.help_why_q to R.string.help_why_a,
            R.string.help_missing_q to R.string.help_missing_a,
            R.string.help_private_q to R.string.help_private_a,
        ),
    )

/** The list of help topics, or the one named [topicId]. */
@Composable
fun HelpRoute(
    topicId: String?,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
) {
    val topic = helpTopics.firstOrNull { it.id == topicId }
    MaxWidthColumn(Modifier.safeDrawingPadding()) {
        BackBar(stringResource(R.string.help_title), onBack)
        if (topic == null) {
            HelpList(helpTopics, onOpen = { onOpen(it.id) }, modifier = Modifier.fillMaxSize())
        } else {
            HelpDetail(topic, Modifier.fillMaxSize())
        }
    }
}

@Composable
fun AboutRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = stringResource(R.string.about_app_name)
    val maker = stringResource(R.string.about_maker)
    val privacy = stringResource(R.string.about_privacy)
    val contact = stringResource(R.string.about_contact)
    val libraries = stringResource(R.string.about_libraries)
    val protobuf = stringResource(R.string.about_protobuf)
    val info =
        remember(context) {
            fun text(id: Int) =
                context.resources
                    .openRawResource(id)
                    .bufferedReader()
                    .use { it.readText() }

            val installed = context.packageManager.getPackageInfo(context.packageName, 0)
            AboutInfo(
                appName = app,
                versionName = installed.versionName.orEmpty(),
                versionCode = installed.longVersionCode,
                maker = maker,
                privacy = privacy,
                contact = AboutContact(contact, ISSUES_URL),
                licenses =
                    listOf(
                        License(libraries, text(R.raw.license_apache)),
                        License(protobuf, text(R.raw.license_protobuf)),
                    ),
            )
        }
    // The whole width: on a half-open foldable the two halves go either side of the hinge.
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        BackBar(stringResource(R.string.about_title), onBack)
        AboutScreen(
            info = info,
            onContact = { context.browse(it.value) },
            modifier = Modifier.fillMaxSize(),
            onPrivacyPolicy = { context.browse(PRIVACY_POLICY_URL) },
            footer = {
                SettingsRow(stringResource(R.string.about_terms), onClick = { context.browse(TERMS_URL) })
            },
        )
    }
}

/** Opens in the browser: the app itself has no network access. */
private fun Context.browse(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, getString(R.string.about_no_browser, url), Toast.LENGTH_LONG).show()
    }
}
