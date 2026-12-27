package com.revolgenx.anilib.home.explore.ui.viewmodel

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.first
import com.revolgenx.anilib.common.data.constant.ExploreSectionOrder
import com.revolgenx.anilib.common.data.store.AppPreferencesDataStore
import com.revolgenx.anilib.common.ext.launch
import com.revolgenx.anilib.setting.ui.viewmodel.ContentOrderData
import kotlinx.coroutines.delay

class ExploreViewModel(private val appPreferencesDataStore: AppPreferencesDataStore): ViewModel() {
    companion object {
        private val lastAutomaticRefreshKey = longPreferencesKey("explore_last_automatic_refresh")
        private const val AUTO_REFRESH_INTERVAL_MS = 60 * 60 * 1000L
    }

    suspend fun shouldRefreshAutomatically(): Boolean {
        val now = System.currentTimeMillis()
        var shouldRefresh = false
        appPreferencesDataStore.dataStore.edit { preferences ->
            val lastRefresh = preferences[lastAutomaticRefreshKey]
            if (lastRefresh == null) {
                // The initial Paging load is already the first fresh load.
                preferences[lastAutomaticRefreshKey] = now
            } else if (now - lastRefresh >= AUTO_REFRESH_INTERVAL_MS) {
                preferences[lastAutomaticRefreshKey] = now
                shouldRefresh = true
            }
        }
        return shouldRefresh
    }
    var showRefreshButton = mutableStateOf(false)

    val exploreSectionContentOrderData = ExploreSectionOrder.entries.map {
        ContentOrderData(
            value = it,
            order = appPreferencesDataStore.getExploreSectionOrder(it),
            isEnabled = appPreferencesDataStore.isExploreSectionEnabled(it)
        )
    }.sortedBy { it.order }

    init {
        launch {
            while (true){
                if(showRefreshButton.value){
                    delay(10000)
                }else{
                    delay(900000)
                    showRefreshButton.value = true
                }
            }
        }
    }
}