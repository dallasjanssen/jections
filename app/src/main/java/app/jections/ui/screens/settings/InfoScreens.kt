package app.jections.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.jections.BuildConfig
import app.jections.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.ui.MainViewModel
import app.jections.ui.components.SwitchRow
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionCard
import app.jections.ui.nav.Nav

@Composable
fun PrivacyScreen(nav: Nav) {
    ScreenScaffold(stringResource(R.string.settings_privacy), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                stringArrayResource(R.array.privacy_paragraphs).forEach { p ->
                    Text(p, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 12.dp))
                }
            }
        }
    }
}

/** Expandable FAQ; questions and answers are paired arrays so translators keep them together. */
@Composable
fun HelpScreen(nav: Nav) {
    val questions = stringArrayResource(R.array.faq_questions)
    val answers = stringArrayResource(R.array.faq_answers)
    var open by remember { mutableIntStateOf(-1) }
    ScreenScaffold(stringResource(R.string.settings_help), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                questions.forEachIndexed { i, q ->
                    Column {
                        TextButton(onClick = { open = if (open == i) -1 else i }, modifier = Modifier.padding(vertical = 4.dp)) {
                            Text(q, style = MaterialTheme.typography.bodyLarge)
                        }
                        if (open == i) {
                            Text(answers.getOrElse(i) { "" }, style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(start = 12.dp, bottom = 12.dp))
                        }
                        HorizontalDivider()
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun AboutScreen(nav: Nav) {
    ScreenScaffold(stringResource(R.string.settings_about), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text(stringResource(R.string.app_full_name), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.app_tagline), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                SectionCard(stringResource(R.string.about_offline_title)) {
                    Text(stringResource(R.string.about_offline_body), style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(12.dp))
                SectionCard(stringResource(R.string.about_sources_title)) {
                    stringArrayResource(R.array.about_sources).forEach { s ->
                        Text("• $s", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                SectionCard(stringResource(R.string.about_disclaimer_title)) {
                    Text(stringResource(R.string.disclaimer_long), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.not_affiliated_notice), style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun WhatsNewScreen(nav: Nav) {
    val context = LocalContext.current
    val text = remember {
        runCatching { context.assets.open("release_notes.md").bufferedReader().use { it.readText() } }.getOrDefault("")
    }
    ScreenScaffold(stringResource(R.string.settings_whats_new), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                text.lines().forEach { line ->
                    when {
                        line.startsWith("## ") -> Text(line.removePrefix("## "), style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                        line.startsWith("# ") -> Text(line.removePrefix("# "), style = MaterialTheme.typography.headlineSmall)
                        line.startsWith("- ") -> Text("• " + line.removePrefix("- "), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(bottom = 4.dp))
                        line.isBlank() -> Spacer(Modifier.height(4.dp))
                        else -> Text(line, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun WidgetsScreen(vm: MainViewModel, nav: Nav) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    ScreenScaffold(stringResource(R.string.settings_widgets), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text(stringResource(R.string.widgets_intro), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                listOf(
                    R.string.widget_next_shot_name to R.string.widget_next_shot_description,
                    R.string.widget_level_compact_name to R.string.widget_level_compact_description,
                ).forEach { (name, desc) ->
                    SectionCard(stringResource(name)) {
                        Text(stringResource(desc), style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(12.dp))
                }
                SwitchRow(
                    title = stringResource(R.string.widget_show_weight),
                    subtitle = stringResource(R.string.widget_show_weight_help),
                    checked = settings.widgetShowWeight,
                    onChange = { show -> vm.updateSettings { it.copy(widgetShowWeight = show) } },
                )
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.widgets_how), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.widgets_battery), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
