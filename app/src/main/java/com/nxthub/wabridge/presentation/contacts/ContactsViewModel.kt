package com.nxthub.wabridge.presentation.contacts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nxthub.wabridge.data.database.entities.Contact
import com.nxthub.wabridge.data.database.entities.ContactGroup
import com.nxthub.wabridge.data.repository.Repository
import com.nxthub.wabridge.data.repository.SaveContactResult
import com.nxthub.wabridge.utils.PhoneUtils
import com.nxthub.wabridge.utils.asState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

class ContactsViewModel(private val repo: Repository) : ViewModel() {
    val query = MutableStateFlow("")
    val groupFilter = MutableStateFlow<Long?>(null)
    val ascending = MutableStateFlow(true)
    val selected = MutableStateFlow<Set<Long>>(emptySet())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    val groups = repo.groups.asState(viewModelScope, emptyList<ContactGroup>())
    val totalCount = repo.contactCount.asState(viewModelScope, 0)

    /** Group names per contact, for the chips on each row. */
    val groupNamesByContact = combine(repo.memberships, repo.groups) { memberships, groups ->
        val names = groups.associate { it.id to it.name }
        memberships.groupBy({ it.contactId }, { names[it.groupId] ?: "" })
    }.flowOn(Dispatchers.Default).asState(viewModelScope, emptyMap<Long, List<String>>())

    val visible = combine(repo.contacts, repo.memberships, query, groupFilter, ascending) { contacts, memberships, q, gf, asc ->
        val inGroup: Set<Long>? = gf?.let { id -> memberships.filter { it.groupId == id }.map { it.contactId }.toSet() }
        val needle = q.trim().lowercase()
        val digits = needle.filter { it.isDigit() }
        val filtered = contacts.filter { c ->
            (inGroup == null || c.id in inGroup) &&
                (needle.isEmpty() ||
                    c.name.lowercase().contains(needle) ||
                    c.email.lowercase().contains(needle) ||
                    (digits.isNotEmpty() && c.whatsappNumber.contains(digits)))
        }
        val result: List<Contact> = if (asc) filtered else filtered.reversed()
        result
    }.flowOn(Dispatchers.Default).asState(viewModelScope, null as List<Contact>?)

    fun toggleSelect(id: Long) {
        selected.value = if (id in selected.value) selected.value - id else selected.value + id
    }

    fun clearSelection() {
        selected.value = emptySet()
    }

    fun selectAllVisible() {
        selected.value = visible.value.orEmpty().map { it.id }.toSet()
    }

    fun deleteSelected() {
        val ids = selected.value
        viewModelScope.launch {
            repo.deleteContacts(ids)
            clearSelection()
            _messages.tryEmit("Deleted ${ids.size} contact${if (ids.size == 1) "" else "s"}")
        }
    }

    fun addSelectedToGroup(group: ContactGroup) {
        val ids = selected.value
        viewModelScope.launch {
            repo.addContactsToGroup(group.id, ids)
            clearSelection()
            _messages.tryEmit("Added ${ids.size} to \"${group.name}\"")
        }
    }
}

class ContactEditViewModel(private val repo: Repository, val contactId: Long?) : ViewModel() {
    var loaded by mutableStateOf(contactId == null)
        private set
    var name by mutableStateOf("")
    var countryCode by mutableStateOf("")
    var mobile by mutableStateOf("")
    var email by mutableStateOf("")
    var notes by mutableStateOf("")
    var selectedGroups by mutableStateOf<Set<Long>>(emptySet())
    var error by mutableStateOf<String?>(null)
    var saving by mutableStateOf(false)
        private set

    private var original: Contact? = null

    val groups = repo.groups.asState(viewModelScope, emptyList<ContactGroup>())
    val allContacts = repo.contacts.asState(viewModelScope, emptyList<Contact>())

    init {
        viewModelScope.launch {
            if (contactId == null) {
                countryCode = repo.getSettings().defaultCountryCode
            } else {
                val c = repo.getContact(contactId)
                if (c != null) {
                    original = c
                    name = c.name
                    countryCode = c.countryCode
                    mobile = c.mobile
                    email = c.email
                    notes = c.notes
                    selectedGroups = repo.getGroupIdsForContact(contactId).toSet()
                }
                loaded = true
            }
        }
    }

    fun toggleGroup(id: Long) {
        selectedGroups = if (id in selectedGroups) selectedGroups - id else selectedGroups + id
    }

    fun save(onDone: (String) -> Unit) {
        val parsed = PhoneUtils.parse(countryCode, mobile)
        when {
            name.isBlank() -> { error = "Please enter a name."; return }
            parsed == null -> { error = "Enter a valid mobile number (8 to 15 digits including country code)."; return }
            email.isNotBlank() && !android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() -> {
                error = "That email address doesn't look right."; return
            }
        }
        parsed!!
        error = null
        saving = true
        viewModelScope.launch {
            val base = original
            val contact = Contact(
                id = base?.id ?: 0,
                name = name.trim(),
                mobile = parsed.national,
                countryCode = parsed.countryCode,
                email = email.trim(),
                notes = notes.trim(),
                whatsappNumber = parsed.full,
                createdAt = base?.createdAt ?: System.currentTimeMillis()
            )
            when (val result = repo.saveContact(contact, selectedGroups)) {
                is SaveContactResult.Saved -> onDone(if (base == null) "Contact added" else "Contact updated")
                is SaveContactResult.Duplicate -> {
                    error = "This number is already saved as \"${result.existing.name}\"."
                }
            }
            saving = false
        }
    }

    fun delete(onDone: (String) -> Unit) {
        val c = original ?: return
        viewModelScope.launch {
            repo.deleteContacts(listOf(c.id))
            onDone("Contact deleted")
        }
    }
}
