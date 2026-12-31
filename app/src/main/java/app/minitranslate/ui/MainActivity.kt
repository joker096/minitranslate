package app.minitranslate.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import app.minitranslate.R

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Только при первом создании: при повороте тот же Intent не должен переводиться заново.
        if (savedInstanceState == null) vm.handleIntent(intent)
        setContent {
            MiniTranslateTheme {
                Surface(Modifier.fillMaxSize()) { App(vm) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.handleIntent(intent)
    }
}

private enum class Section(val title: String) {
    Translate("Перевод"),
    Dialog("Диалог"),
    Languages("Языки"),
    History("История"),
    Help("Справка"),
}

@Composable
private fun App(vm: AppViewModel) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    val current = Section.entries[section]
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(vm::recognize)
    }
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
    ) {
        Column(Modifier.weight(1f)) {
            when (current) {
                Section.Translate -> TranslateTab(vm, onPickImage = { pickImage.launch("image/*") })
                Section.Dialog -> DialogTab(vm)
                Section.Languages -> PackagesTab(vm)
                Section.Help -> HelpTab()
                Section.History -> HistoryTab(vm, onOpen = {
                    vm.restore(it)
                    section = Section.Translate.ordinal
                })
            }
        }
        NavigationBar {
            Section.entries.forEachIndexed { i, s ->
                NavigationBarItem(
                    selected = section == i,
                    onClick = { section = i },
                    icon = { Icon(painterResource(sectionIcon(s)), contentDescription = null) },
                    label = { Text(s.title) },
                )
            }
        }
    }
}

private fun sectionIcon(s: Section): Int = when (s) {
    Section.Translate -> R.drawable.ic_nav_translate
    Section.Dialog -> R.drawable.ic_nav_dialog
    Section.Languages -> R.drawable.ic_nav_languages
    Section.History -> R.drawable.ic_nav_history
    Section.Help -> R.drawable.ic_nav_help
}
