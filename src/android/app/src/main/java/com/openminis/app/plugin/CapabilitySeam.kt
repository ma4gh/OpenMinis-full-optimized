package com.openminis.app.plugin

/**
 * 008 能力缝合（Capability Seam）：一个能力要有定义、提供方、消费方三方才完整。
 *
 * 来源：deepseek-ai/deepseek-harness（MIT），docs/architecture.md
 * 的 Capability seams 一节（只读网页核对 2026-12-05）：
 * - "A **seam** is a swappable capability with three roles: a
 *   **Service Definition** declaring the interface, a **Service
 *   Provider** implementing it, and a **Consumer** using it,
 *   commonly a model-facing tool. A package may combine roles,
 *   but one role alone is not a seam; adding a capability means
 *   designing all three."
 * - "Seams are why one provider swap changes the whole product.
 *   Filesystem and subprocess providers share one execution world,
 *   so pointing them at a remote sandbox moves Bash, PTY, and LSP
 *   with them, with no provider forks."
 *   ——换一个提供方，整个产品跟着变：文件系统与子进程提供方
 *   共用一个执行世界，指到远端沙箱，Bash、PTY、LSP 就一起
 *   过去了，不用分叉。
 *
 * 落到 OpenMinis 上：
 * - Definition 是接口名（例如 `fs.read`、`shell.exec`），
 *   Provider 是实现它的插件，Consumer 是调它的工具/Agent。
 * - 换提供方 = 换实现：例如把 `shell.exec` 的提供方从
 *   “本机沙箱”换成“远端沙箱”，所有调 shell 的工具都不用改。
 * - 三方缺一不可：只有定义没有提供方，调用方注册时就
 *   大声失败（见 PluginRegistry 的依赖检查）；只有提供方
 *   没有消费方，这个能力永远没人用，要标出来。
 */
object CapabilitySeam {

    /** 一个能力缝：定义 + 提供方 + 消费方。 */
    data class Seam(
        /** 定义名，例如 `fs.read`、`shell.exec`、`tools.app_manager`。 */
        val definition: String,
        /** 提供方的插件 id（可空：没人提供）。 */
        val provider: String?,
        /** 消费方（工具名或 Agent 名）。 */
        val consumers: List<String> = emptyList(),
    ) {
        /** 三方齐全才算完整缝合。 */
        fun isComplete(): Boolean = provider != null && consumers.isNotEmpty()

        /** 只有定义、没人提供也没人消费：占位缝，调用方要大声失败。 */
        fun isOrphaned(): Boolean = provider == null && consumers.isEmpty()
    }

    /**
     * 从注册表里拼出所有缝：定义 = 每个插件提供的服务名；
     * 提供方 = 提供该服务的插件 id；消费方由调用方传入
     * （工具名 → 它依赖的服务名）。
     */
    fun buildSeams(
        registry: PluginRegistry,
        consumersByService: Map<String, List<String>>,
    ): List<Seam> {
        val providers = mutableMapOf<String, String>()
        for (manifest in registry.listAll()) {
            for (service in manifest.provides) {
                // 同一个服务两个插件都提供：先注册的赢，后注册的在冲突里说明。
                providers.putIfAbsent(service, manifest.id.value)
            }
        }
        val definitions = (providers.keys + consumersByService.keys).sorted()
        return definitions.map { def ->
            Seam(
                definition = def,
                provider = providers[def],
                consumers = consumersByService[def] ?: emptyList(),
            )
        }
    }

    /** 换提供方：返回换完之后的缝（只改记录，不改注册表；真正换要走卸载+安装）。 */
    fun swapProvider(seam: Seam, newProvider: String?): Seam = seam.copy(provider = newProvider)

    /** 找出“定义了但没人提供”的缝：调用方在启动时就要报出来，不要等用到时才崩。 */
    fun missingProviders(seams: List<Seam>): List<String> =
        seams.filter { it.provider == null && it.consumers.isNotEmpty() }.map { it.definition }
}
