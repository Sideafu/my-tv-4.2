package top.yogiczy.mytv.core.data.entities.iptvsource

import kotlinx.serialization.Serializable

/**
 * 直播源列表
 */
@Serializable
data class IptvSourceList(
    val value: List<IptvSource> = emptyList(),
) : List<IptvSource> by value
