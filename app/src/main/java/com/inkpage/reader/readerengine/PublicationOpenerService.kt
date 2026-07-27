package com.inkpage.reader.readerengine

import com.inkpage.reader.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.toUrl
import org.readium.r2.streamer.PublicationOpener
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 使用 Readium 打开电子书文件，产出可供渲染的 [Publication]。
 *
 * 负责所有格式（EPUB / PDF / TXT / CBZ）的统一打开逻辑。
 * 调用方在使用完毕后必须调用 [Publication.close]。
 */
@Singleton
class PublicationOpenerService @Inject constructor(
    private val assetRetriever: AssetRetriever,
    private val publicationOpener: PublicationOpener,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    /** 打开内部存储中的书籍文件。失败返回 null。 */
    suspend fun open(file: File): Publication? = withContext(ioDispatcher) {
        if (!file.exists()) {
            Timber.e("书籍文件不存在: ${file.absolutePath}")
            return@withContext null
        }
        val asset = assetRetriever.retrieve(file.toUrl())
            .getOrElse {
                Timber.e("检索资源失败: $it")
                return@withContext null
            }
        publicationOpener.open(asset, allowUserInteraction = false)
            .getOrElse {
                Timber.e("打开出版物失败: $it")
                asset.close()
                return@withContext null
            }
    }
}
