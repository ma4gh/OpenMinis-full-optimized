package com.openminis.app.plugin

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 文件夹安装的持久化授权存根：只存 SAF tree URI 字符串，不存文件内容。
 *
 * 流程：用户用 ACTION_OPEN_DOCUMENT_TREE 选文件夹装插件，安装成功落盘后
 * [PluginInstallFlow] 调 [remember] 拿持久授权（takePersistableUriPermission，
 * READ）并把 URI 字符串按插件 id 存进 SharedPreferences；下次在插件详情里
 * 点“从文件夹更新”时 [PluginInstallFlow.prepareUpdateFromSavedFolder]
 * 直接用存着的 URI 重读文件夹，不用重新选。
 *
 * 失效处理（不静默失败）：
 * - 存着的 URI 不在 [android.content.ContentResolver.getPersistedUriPermissions]
 *   里（用户在系统设置里收回授权、换设备、清数据）→ [savedUri] 返回 null，
 *   调用方清掉存根并明确提示“授权已失效，请重新选择文件夹更新”。
 * - 拿持久授权失败（个别 provider 不支持 persistable grant）→ [remember]
 *   返回 false，不存 URI，安装本身不受影响（下次更新走选文件夹入口）。
 * - 卸载插件时调用方调 [forget] 清掉存根并释放持久授权，不留长期授权。
 *
 * 只存 URI 字符串：插件文件本身永远只在 filesDir/minis-global/plugins/<id>/
 * 里，不存在这里；换了文件夹（用户重选另一个文件夹装同一插件）时
 * [remember] 会释放旧 URI 的持久授权再存新的，不留多余授权。
 */
object PluginFolderAuthStore {

    private const val PREFS_NAME = "minis_plugin_folder_auth"
    private const val KEY_PREFIX = "folder_uri:"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * 记住一次文件夹安装的授权：先拿持久读授权，拿到才存 URI 字符串。
     * 拿不到（provider 不支持 persistable）返回 false，不存、不拦安装。
     * 同一插件之前存过别的 URI 时先释放旧的持久授权。
     */
    fun remember(context: Context, pluginId: String, treeUri: Uri): Boolean {
        val oldRaw = prefs(context).getString(KEY_PREFIX + pluginId, null)
        val persisted = try {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
            true
        } catch (e: Exception) {
            false
        }
        if (!persisted) return false
        if (oldRaw != null && oldRaw != treeUri.toString()) {
            runCatching { Uri.parse(oldRaw) }.getOrNull()?.let { oldUri ->
                runCatching {
                    context.contentResolver.releasePersistableUriPermission(
                        oldUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
        }
        prefs(context).edit().putString(KEY_PREFIX + pluginId, treeUri.toString()).apply()
        return true
    }

    /**
     * 该插件存着的、且系统侧仍持有持久读授权的 tree URI；没有或已失效返回 null。
     * 只做“存根 + 授权表”两道检查，不读文件夹内容——真读不到时由调用方
     * 按读文件夹的失败原因处理（见 [PluginInstallFlow.prepareUpdateFromSavedFolder]）。
     */
    fun savedUri(context: Context, pluginId: String): Uri? {
        val raw = prefs(context).getString(KEY_PREFIX + pluginId, null) ?: return null
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
        val held = context.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
        return if (held) uri else null
    }

    /** 是否有可直接复用的已授权文件夹（详情页“从文件夹更新”的提示用）。 */
    fun hasSaved(context: Context, pluginId: String): Boolean = savedUri(context, pluginId) != null

    /** 清掉存根并释放持久授权（卸载插件 / 授权失效时调；释放失败不抛）。 */
    fun forget(context: Context, pluginId: String) {
        val raw = prefs(context).getString(KEY_PREFIX + pluginId, null)
        if (raw != null) {
            runCatching { Uri.parse(raw) }.getOrNull()?.let { uri ->
                runCatching {
                    context.contentResolver.releasePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
            prefs(context).edit().remove(KEY_PREFIX + pluginId).apply()
        }
    }
}
