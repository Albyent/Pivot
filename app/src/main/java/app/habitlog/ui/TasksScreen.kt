package app.habitlog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.habitlog.data.Task
import app.habitlog.data.TaskCategory
import app.habitlog.model.dayLabel

internal const val UNCATEGORIZED_TASKS = 0L

@Composable
internal fun TasksScreen(
    tasks: List<Task>,
    categories: List<TaskCategory>,
    categoryFilter: Long?,
    showCompleted: Boolean,
    now: Long,
    onCategories: () -> Unit,
    onToggleCompletedVisibility: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onComplete: (Long, Boolean) -> Unit,
) {
    val categoryNames = remember(categories) { categories.associate { it.id to it.name } }
    val filtered = remember(tasks, categoryFilter) {
        if (categoryFilter == null) tasks else tasks.filter { (it.categoryId ?: UNCATEGORIZED_TASKS) == categoryFilter }
    }
    val (open, completed) = remember(filtered) {
        val (pending, done) = filtered.partition { it.doneDay == null }
        pending.sortedWith(compareBy({ it.dueDay ?: Long.MAX_VALUE }, Task::id)) to
            done.sortedWith(compareByDescending<Task> { it.doneDay }.thenByDescending(Task::id))
    }
    val filterLabel = when (categoryFilter) {
        null -> "All categories"
        UNCATEGORIZED_TASKS -> "Uncategorized"
        else -> categoryNames[categoryFilter] ?: "All categories"
    }
    val shownCategories = if (categoryFilter == null) categoryNames else emptyMap()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ActionPill(
                filterLabel,
                onCategories,
                Modifier.weight(1f),
                active = categoryFilter != null,
                trailingIcon = Icons.Outlined.ExpandMore,
            )
            ActionPill(
                if (showCompleted) "Hide completed" else "Show completed",
                onToggleCompletedVisibility,
                icon = if (showCompleted) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
            )
        }
        LazyColumn(contentPadding = screenPadding) {
            item("to-do") {
                Column {
                    SectionTitle("To do") {
                        ActionPill("New task", onAdd, icon = Icons.Outlined.Add, active = true)
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (open.isEmpty()) {
                item("no-open-tasks") {
                    Panel {
                        val text = when {
                            completed.isNotEmpty() -> "You’re caught up."
                            categoryFilter == null -> "No tasks yet."
                            else -> "No tasks in this category."
                        }
                        Text(text, Modifier.padding(16.dp), color = Ink.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            taskRows(open, shownCategories, now, onEdit, onComplete)
            if (showCompleted && completed.isNotEmpty()) {
                item("completed") {
                    Column {
                        Spacer(Modifier.height(12.dp))
                        SectionTitle("Completed")
                        Spacer(Modifier.height(5.dp))
                    }
                }
                taskRows(completed, shownCategories, now, onEdit, onComplete)
            }
        }
    }
}

private fun LazyListScope.taskRows(
    tasks: List<Task>,
    categoryNames: Map<Long, String>,
    now: Long,
    onEdit: (Long) -> Unit,
    onComplete: (Long, Boolean) -> Unit,
) {
    itemsIndexed(tasks, key = { _, task -> task.id }) { index, task ->
        TaskRow(
            task = task,
            category = task.categoryId?.let(categoryNames::get),
            now = now,
            first = index == 0,
            last = index == tasks.lastIndex,
            onEdit = { onEdit(task.id) },
            onComplete = { onComplete(task.id, it) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskRow(
    task: Task,
    category: String?,
    now: Long,
    first: Boolean,
    last: Boolean,
    onEdit: () -> Unit,
    onComplete: (Boolean) -> Unit,
) {
    val done = task.doneDay != null
    val due = task.dueDay
    val top = if (first) 12.dp else 0.dp
    val bottom = if (last) 12.dp else 0.dp
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(top, top, bottom, bottom),
        color = Ink.panel,
    ) {
        Column {
            Row(Modifier.padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(done, onComplete, modifier = Modifier.semantics {
                    contentDescription = if (done) "Reopen ${task.name}" else "Complete ${task.name}"
                })
                Row(
                    Modifier.weight(1f).heightIn(min = 58.dp)
                        .clickable(onClickLabel = "Edit task", onClick = onEdit)
                        .padding(start = 3.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            task.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (done) Ink.muted else Ink.text,
                            textDecoration = if (done) TextDecoration.LineThrough else null,
                        )
                        if (due != null || category != null) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(11.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                if (due != null) {
                                    val overdue = due < now && !done
                                    val dueLabel = when {
                                        due == now -> "Today"
                                        overdue -> "Overdue · " + dayLabel(due)
                                        else -> dayLabel(due)
                                    }
                                    TaskMetadata(dueLabel, Icons.Outlined.CalendarToday,
                                        if (overdue) Ink.danger else Ink.muted)
                                }
                                if (category != null) TaskMetadata(category, taskCategoryIcon, Ink.muted)
                            }
                        }
                    }
                    Icon(Icons.Outlined.ChevronRight, null, Modifier.size(17.dp), tint = Ink.dim)
                }
            }
            if (!last) HorizontalDivider(Modifier.padding(start = 54.dp, end = 12.dp), color = Ink.border)
        }
    }
}

@Composable
private fun TaskMetadata(label: String, icon: ImageVector, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, Modifier.size(12.dp), tint = color)
        Text(label, color = color, style = MaterialTheme.typography.bodySmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
