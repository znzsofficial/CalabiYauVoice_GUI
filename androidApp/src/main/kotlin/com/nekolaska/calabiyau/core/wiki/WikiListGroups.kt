package com.nekolaska.calabiyau.core.wiki

/** Keep the latest group order and errors; only failed groups may borrow previously visible items. */
internal fun <Group, Key> retainFailedWikiListGroups(
    previous: List<Group>,
    incoming: List<Group>,
    key: (Group) -> Key,
    failed: (Group) -> Boolean,
    retain: (incoming: Group, previous: Group) -> Group
): List<Group> {
    if (previous.isEmpty() || incoming.none(failed)) return incoming
    val previousByKey = previous.associateBy(key)
    return incoming.map { group ->
        if (!failed(group)) return@map group
        val old = previousByKey[key(group)] ?: return@map group
        retain(group, old)
    }
}
