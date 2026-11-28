package com.nxthub.wabridge.presentation.groups

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nxthub.wabridge.data.database.dao.GroupWithCount
import com.nxthub.wabridge.data.database.entities.Contact
import com.nxthub.wabridge.data.database.entities.ContactGroup
import com.nxthub.wabridge.data.repository.GROUP_COLORS
import com.nxthub.wabridge.data.repository.Repository
import com.nxthub.wabridge.utils.asState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class GroupsViewModel(repo: Repository) : ViewModel() {
    val groups = repo.groupsWithCount.asState(viewModelScope, null as List<GroupWithCount>?)
}

class GroupEditViewModel(private val repo: Repository, private val groupId: Long?) : ViewModel() {
    var loaded by mutableStateOf(groupId == null)
        private set
    var name by mutableStateOf("")
    var description by mutableStateOf("")
    var icon by mutableStateOf("groups")
    var color by mutableStateOf(GROUP_COLORS[0])
    var error by mutableStateOf<String?>(null)

    private var original: ContactGroup? = null

    init {
        if (groupId != null) {
            viewModelScope.launch {
                repo.getGroup(groupId)?.let {
                    original = it
                    name = it.name
                    description = it.description
                    icon = it.icon
                    color = it.color
                }
                loaded = true
            }
        }
    }

    fun save(onDone: (Long) -> Unit) {
        if (name.isBlank()) {
            error = "Please enter a group name."
            return
        }
        viewModelScope.launch {
            if (repo.groupNameExists(name, original?.id ?: 0L)) {
                error = "A group with this name already exists."
                return@launch
            }
            val base = original
            val id = repo.saveGroup(
                ContactGroup(
                    id = base?.id ?: 0,
                    name = name.trim(),
                    description = description.trim(),
                    icon = icon,
                    color = color,
                    createdAt = base?.createdAt ?: System.currentTimeMillis()
                )
            )
            onDone(id)
        }
    }
}

class GroupDetailViewModel(private val repo: Repository, val groupId: Long) : ViewModel() {
    val query = MutableStateFlow("")
    val selected = MutableStateFlow<Set<Long>>(emptySet())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    /** The group, or null once it has been deleted. */
    val group = repo.groupsWithCount
        .map { list -> list.firstOrNull { it.group.id == groupId } }
        .asState(viewModelScope, null as GroupWithCount?)

    val otherGroups = repo.groups
        .map { list -> list.filter { it.id != groupId } }
        .asState(viewModelScope, emptyList<ContactGroup>())

    val members = combine(repo.contacts, repo.observeMemberIds(groupId), query) { contacts, ids, q ->
        val idSet = ids.toSet()
        val needle = q.trim().lowercase()
        val digits = needle.filter { it.isDigit() }
        val result: List<Contact> = contacts.filter { c ->
            c.id in idSet && (needle.isEmpty() || c.name.lowercase().contains(needle) ||
                (digits.isNotEmpty() && c.whatsappNumber.contains(digits)))
        }
        result
    }.flowOn(Dispatchers.Default).asState(viewModelScope, null as List<Contact>?)

    fun toggle(id: Long) {
        selected.value = if (id in selected.value) selected.value - id else selected.value + id
    }

    fun clearSelection() {
        selected.value = emptySet()
    }

    fun selectAll() {
        selected.value = members.value.orEmpty().map { it.id }.toSet()
    }

    fun removeSelected() {
        val ids = selected.value
        viewModelScope.launch {
            repo.removeMembers(groupId, ids)
            clearSelection()
            _messages.tryEmit("Removed ${ids.size} from the group (contacts are kept)")
        }
    }

    fun moveSelected(target: ContactGroup) {
        val ids = selected.value
        viewModelScope.launch {
            repo.moveMembers(groupId, target.id, ids)
            clearSelection()
            _messages.tryEmit("Moved ${ids.size} to \"${target.name}\"")
        }
    }

    fun deleteGroup(onDone: () -> Unit) {
        val g = group.value?.group ?: return
        viewModelScope.launch {
            repo.deleteGroup(g)
            onDone()
        }
    }
}

class GroupAddMembersViewModel(private val repo: Repository, private val groupId: Long) : ViewModel() {
    val query = MutableStateFlow("")
    val selected = MutableStateFlow<Set<Long>>(emptySet())

    val candidates = combine(repo.contacts, repo.observeMemberIds(groupId), query) { contacts, ids, q ->
        val idSet = ids.toSet()
        val needle = q.trim().lowercase()
        val digits = needle.filter { it.isDigit() }
        val result: List<Contact> = contacts.filter { c ->
            c.id !in idSet && (needle.isEmpty() || c.name.lowercase().contains(needle) ||
                (digits.isNotEmpty() && c.whatsappNumber.contains(digits)))
        }
        result
    }.flowOn(Dispatchers.Default).asState(viewModelScope, null as List<Contact>?)

    fun toggle(id: Long) {
        selected.value = if (id in selected.value) selected.value - id else selected.value + id
    }

    fun selectAll() {
        selected.value = candidates.value.orEmpty().map { it.id }.toSet()
    }

    fun add(onDone: (Int) -> Unit) {
        val ids = selected.value
        viewModelScope.launch {
            repo.addContactsToGroup(groupId, ids)
            onDone(ids.size)
        }
    }
}
