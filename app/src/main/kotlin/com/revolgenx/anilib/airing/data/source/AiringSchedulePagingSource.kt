package com.revolgenx.anilib.airing.data.source

import com.revolgenx.anilib.airing.data.field.AiringScheduleField
import com.revolgenx.anilib.airing.data.service.AiringScheduleService
import com.revolgenx.anilib.common.data.model.PageModel
import com.revolgenx.anilib.common.data.source.BasePagingSource
import com.revolgenx.anilib.common.ui.model.BaseModel
import com.revolgenx.anilib.common.ui.model.HeaderModel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.single
import java.time.Instant


class AiringSchedulePagingSource(
    field: AiringScheduleField,
    private val service: AiringScheduleService
) : BasePagingSource<BaseModel, AiringScheduleField>(field) {
    private var lastHeader: String = ""
    override suspend fun loadPage(): PageModel<BaseModel> {
        return service.getAiringSchedule(field).map {
            val schedules = if (!field.notYetAired && !field.isWeeklyTypeDate) {
                val now = Instant.now().epochSecond
                it.data.orEmpty().sortedWith(
                    compareBy<com.revolgenx.anilib.airing.ui.model.AiringScheduleModel> { schedule ->
                        if (schedule.airingAt.toLong() <= now) 0 else 1
                    }.thenBy { schedule ->
                        if (schedule.airingAt.toLong() <= now) -schedule.airingAt else schedule.airingAt
                    }
                )
            } else it.data.orEmpty()
            if (field.isWeeklyTypeDate) {
                val results = mutableListOf<BaseModel>()
                for (airingMediaModel in schedules) {
                    val header =
                        airingMediaModel.airingAtModel.airingDay

                    if (header != lastHeader) {
                        results.add(HeaderModel(header))
                        lastHeader = header
                    }
                    results.add(airingMediaModel)
                }
                PageModel(it.pageInfo, results)
            } else if (!field.notYetAired) it.copy(data = schedules) else it
        }.single() as PageModel<BaseModel>
    }
}