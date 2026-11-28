package com.nxthub.wabridge.domain.usecase

import com.nxthub.wabridge.data.database.entities.Contact
import com.nxthub.wabridge.data.database.entities.ContactGroup
import com.nxthub.wabridge.data.database.entities.GroupMembership
import com.nxthub.wabridge.domain.model.ResolvedRecipient
import com.nxthub.wabridge.domain.model.Selection

object RecipientResolver {

    /**
     * Union of: all contacts / selected groups / individually selected contacts,
     * minus excluded contacts, with duplicate numbers removed.
     * [contacts] is expected to already be sorted alphabetically.
     */
    fun resolve(
        selection: Selection,
        contacts: List<Contact>,
        memberships: List<GroupMembership>,
        groups: List<ContactGroup>
    ): List<ResolvedRecipient> {
        if (!selection.all && selection.groupIds.isEmpty() && selection.contactIds.isEmpty()) {
            return emptyList()
        }
        val groupNames = groups.associate { it.id to it.name }
        val selectedGroupsByContact = HashMap<Long, MutableList<Long>>()
        for (m in memberships) {
            if (m.groupId in selection.groupIds) {
                selectedGroupsByContact.getOrPut(m.contactId) { mutableListOf() }.add(m.groupId)
            }
        }
        val seenNumbers = HashSet<String>()
        val result = ArrayList<ResolvedRecipient>()
        for (c in contacts) {
            if (c.id in selection.excludedIds) continue
            val viaGroups = selectedGroupsByContact[c.id]
            val included = selection.all || c.id in selection.contactIds || !viaGroups.isNullOrEmpty()
            if (!included) continue
            if (!seenNumbers.add(c.whatsappNumber)) continue
            val label = viaGroups
                ?.mapNotNull { groupNames[it] }
                ?.minWithOrNull(String.CASE_INSENSITIVE_ORDER)
                ?: ""
            result.add(ResolvedRecipient(c, label))
        }
        return result
    }
}
