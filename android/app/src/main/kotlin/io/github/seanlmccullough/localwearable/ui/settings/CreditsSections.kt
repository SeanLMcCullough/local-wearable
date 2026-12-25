package io.github.seanlmccullough.localwearable.ui.settings

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import org.json.JSONObject

/** A study or guideline the scores use, from docs/sources.json. */
private data class Source(
    val authors: String,
    val title: String,
    val published: String,
    val link: String,
    val licence: String,
    val use: String,
)

private fun sources(context: Context): Pair<String, List<Source>> {
    val json =
        JSONObject(
            context.assets
                .open("sources.json")
                .bufferedReader()
                .use { it.readText() },
        )
    val list = json.getJSONArray("sources")
    return json.getString("note") to
        (0 until list.length()).map {
            val s = list.getJSONObject(it)
            Source(
                s.getString("authors"),
                s.getString("title"),
                s.getString("published"),
                s.getString("link"),
                s.getString("licence"),
                s.getString("use"),
            )
        }
}

/** Credits the research behind the insights and its authors. */
@Composable
internal fun SourcesSection() {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val (note, list) = remember { sources(context) }
    Text(note)
    for (source in list) {
        Card(Modifier.fillMaxWidth().clickable(role = Role.Button) { uri.openUri(source.link) }) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(source.title, style = MaterialTheme.typography.titleSmall)
                Text(source.authors, style = MaterialTheme.typography.bodySmall)
                Text(
                    "${source.published} · ${source.licence}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(stringResource(R.string.source_used_for, source.use), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** A library the app is built with, from the list the build makes of them. */
private data class Library(
    val name: String,
    val version: String,
    val by: String?,
    val website: String?,
    val licences: List<Pair<String, String>>,
)

private fun libraries(context: Context): List<Library> {
    val json =
        JSONObject(
            context.resources
                .openRawResource(R.raw.aboutlibraries)
                .bufferedReader()
                .use { it.readText() },
        )
    val licences = json.getJSONObject("licenses")
    val list = json.getJSONArray("libraries")
    return (0 until list.length())
        .map { i ->
            val lib = list.getJSONObject(i)
            val ids = lib.optJSONArray("licenses")
            Library(
                name = lib.optString("name").ifBlank { lib.getString("uniqueId") },
                version = lib.optString("artifactVersion"),
                by = lib.optJSONObject("organization")?.optString("name")?.ifBlank { null },
                website = lib.optString("website").ifBlank { null },
                licences =
                    (0 until (ids?.length() ?: 0)).mapNotNull { k ->
                        licences.optJSONObject(ids!!.getString(k))?.let { it.optString("name") to it.optString("content") }
                    },
            )
        }.sortedBy { it.name.lowercase() }
}

/** Every library in the app with its licence, made from the build so it can't drift. */
@Composable
internal fun LicencesSection() {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val list = remember { libraries(context) }
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    Text(stringResource(R.string.licences_about))
    Card(Modifier.fillMaxWidth()) {
        list.forEachIndexed { i, lib ->
            if (i > 0) HorizontalDivider()
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { shown = lib.name }.padding(16.dp, 12.dp)) {
                Text(lib.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    listOfNotNull(
                        lib.version.ifBlank { null },
                        lib.by,
                        lib.licences.joinToString { it.first }.ifBlank { null },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    list.firstOrNull { it.name == shown }?.let { lib ->
        AlertDialog(
            onDismissRequest = { shown = null },
            title = { Text(lib.name) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(lib.licences.joinToString("\n\n") { it.second.ifBlank { it.first } }, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton({ shown = null }) { Text(stringResource(R.string.ok)) } },
            dismissButton = lib.website?.let { site -> { TextButton({ uri.openUri(site) }) { Text(stringResource(R.string.website)) } } },
        )
    }
}
