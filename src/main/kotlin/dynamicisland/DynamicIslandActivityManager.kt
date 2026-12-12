package com.custom.statusbar.dynamicisland

import com.custom.statusbar.dynamicisland.model.DynamicIslandActivity

class DynamicIslandActivityManager {
    private val active = LinkedHashMap<String, DynamicIslandActivity>()

    fun upsert(activity: DynamicIslandActivity): List<DynamicIslandActivity> {
        active[activity.id] = activity
        return topTwo()
    }

    fun remove(id: String): List<DynamicIslandActivity> {
        active.remove(id)
        return topTwo()
    }

    fun clearAll(): List<DynamicIslandActivity> {
        active.clear()
        return emptyList()
    }

    fun topTwo(): List<DynamicIslandActivity> =
        active.values.sortedBy { it.priority.rank }.take(2)
}
