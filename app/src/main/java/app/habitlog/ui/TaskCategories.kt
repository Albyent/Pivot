package app.habitlog.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.habitlog.data.MAX_TASK_CATEGORY_NAME
import app.habitlog.data.TaskCategory
import app.habitlog.data.taskCategoryKey

internal val taskCategoryIcon get() = Icons.AutoMirrored.Outlined.Label

@Composable
internal fun TaskCategoriesSheet(
    categories: List<TaskCategory>,
    selected: Long?,
    onSelect: (Long?) -> Unit,
    onSave: (Long?, String, (TaskCategory?) -> Unit) -> Unit,
    onDelete: (TaskCategory) -> Unit,
) {
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val id = editingId
    val category = categories.find { it.id == id }
    if (id != null && (id == 0L || category != null)) {
        key(id) {
            BackHandler { editingId = null }
            TaskCategoryForm(
                categories = categories,
                category = category,
                onBack = { editingId = null },
                onSave = { name, result -> onSave(category?.id, name, result) },
                onSaved = {
                    editingId = null
                    if (category == null) onSelect(it.id)
                },
                onDelete = category?.let { { onDelete(it) } },
            )
        }
    } else {
        TaskCategoryPicker(
            categories = categories,
            selected = selected,
            filter = true,
            onSelect = onSelect,
            onCreate = { editingId = 0L },
            onEdit = { editingId = it.id },
        )
    }
}

@Composable
internal fun TaskCategoryPicker(
    categories: List<TaskCategory>,
    selected: Long?,
    filter: Boolean,
    onSelect: (Long?) -> Unit,
    onCreate: () -> Unit,
    onEdit: ((TaskCategory) -> Unit)? = null,
    onBack: (() -> Unit)? = null,
) {
    val sorted = remember(categories) { categories.sortedBy { taskCategoryKey(it.name) } }
    Column(
        Modifier.fillMaxWidth().padding(start = 21.dp, end = 21.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (filter) "Categories" else "Choose category",
                Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            ActionPill("New category", onCreate, icon = Icons.Outlined.Add, active = true)
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp).selectableGroup()) {
            if (filter) {
                item("all-categories") {
                    CategoryChoice("All tasks", null, selected == null, { onSelect(null) })
                }
            }
            item("uncategorized") {
                val unassigned = if (filter) UNCATEGORIZED_TASKS else null
                CategoryChoice(
                    if (filter) "Uncategorized" else "No category", null,
                    selected == unassigned, { onSelect(unassigned) },
                )
            }
            items(sorted, key = TaskCategory::id) { category ->
                CategoryChoice(
                    category.name, category, selected == category.id, { onSelect(category.id) },
                    onEdit?.let { edit -> { edit(category) } },
                )
            }
        }
        if (onBack != null) TextButton(onClick = onBack) { Text("Back to task") }
    }
}

@Composable
private fun CategoryChoice(
    label: String,
    category: TaskCategory?,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: (() -> Unit)? = null,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 52.dp)
                    .selectable(selected, role = Role.RadioButton, onClick = onSelect)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val icon = if (category == null) Icons.Outlined.Checklist else taskCategoryIcon
                Icon(icon, null, Modifier.size(19.dp), tint = if (selected) Ink.primary else Ink.dim)
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(17.dp), tint = Ink.primary)
            }
            if (onEdit != null) {
                IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "Edit $label", tint = Ink.dim) }
            }
        }
        HorizontalDivider(color = Ink.border)
    }
}

@Composable
internal fun TaskCategoryForm(
    categories: List<TaskCategory>,
    category: TaskCategory?,
    onBack: () -> Unit,
    onSave: (String, (TaskCategory?) -> Unit) -> Unit,
    onSaved: (TaskCategory) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(category?.name.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by rememberSaveable { mutableStateOf(false) }
    val key = taskCategoryKey(name)
    val duplicate = key.isNotEmpty() && categories.any { it.id != category?.id && taskCategoryKey(it.name) == key }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun closeKeyboard() {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }

    EditorContent(if (category == null) "New category" else "Edit category") {
        OutlinedTextField(
            name,
            {
                if (it.length <= MAX_TASK_CATEGORY_NAME) {
                    name = it
                    saveFailed = false
                }
            },
            Modifier.fillMaxWidth(),
            enabled = !saving,
            label = { Text("Category name") },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            isError = duplicate || saveFailed,
            supportingText = if (duplicate || saveFailed) ({
                Text(if (duplicate) "This category name is already in use." else "Couldn’t save the category. Try again.")
            }) else null,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = { closeKeyboard(); onBack() },
                enabled = !saving,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("Cancel") }
            Button(
                onClick = {
                    saving = true
                    closeKeyboard()
                    onSave(name) { saved ->
                        saving = false
                        if (saved == null) saveFailed = true else onSaved(saved)
                    }
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.small,
                enabled = key.isNotEmpty() && !duplicate && !saving,
            ) { Text(if (category == null) "Create category" else "Save category") }
        }
        if (onDelete != null) {
            TextButton(onClick = { closeKeyboard(); onDelete() }, enabled = !saving) {
                Text("Delete category", color = Ink.danger)
            }
        }
    }
}
