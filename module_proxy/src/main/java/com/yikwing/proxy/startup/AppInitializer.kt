package com.yikwing.proxy.startup

import android.annotation.SuppressLint
import android.app.Application
import android.util.Log

class AppInitializer(
    private val context: Application,
) {
    private val taskList = mutableListOf<Initializer<*>>()

    // Lifecycle: Collecting (addTask allowed) --build()--> Built (terminal).
    // Initializers are not idempotent (SDK init, DI setup), so running them twice is a bug.
    private var built = false

    companion object {
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: AppInitializer? = null

        fun getInstance(context: Application): AppInitializer =
            instance ?: synchronized(this) {
                instance ?: AppInitializer(context).also { instance = it }
            }
    }

    /** @throws IllegalStateException if [build] has already been called. */
    @Synchronized
    fun addTask(initializer: Initializer<*>): AppInitializer {
        check(!built) { "AppInitializer already built; addTask must be called before build()" }
        taskList.add(initializer)
        return this
    }

    /**
     * Runs all tasks once in dependency order.
     *
     * Marks the initializer as built before running, so a failed build (cycle, throwing task)
     * is not retried: re-running half-finished initializers is worse than failing fast.
     *
     * @throws IllegalStateException if called more than once, or on circular / missing dependencies.
     */
    @Synchronized
    fun build(debug: Boolean = false) {
        check(!built) { "AppInitializer.build() must only be called once" }
        built = true
        val discoverList = discover(taskList)

        discoverList.forEach {
            if (debug) Log.d("AppInitializer", "${it.javaClass.simpleName} run")
            it.create(context = context)
        }
    }

    /**
     * 使用拓扑排序（Kahn's 算法）解析任务依赖关系
     *
     * 算法思路：
     * 1. 校验未注册依赖：所有声明的依赖必须在 taskList 中注册
     * 2. 构建反向依赖图：记录哪些任务依赖当前任务
     * 3. 计算入度：每个任务的依赖数量
     * 4. 零入度入队：无依赖的任务可立即执行
     * 5. 逐个消除：处理任务后，减少依赖它的任务的入度
     * 6. 循环检测：如果无法处理所有任务，说明存在循环依赖
     *
     * 时间复杂度：O(V + E)，V=任务数，E=依赖边数
     * 空间复杂度：O(V + E)
     */
    private fun discover(taskList: List<Initializer<*>>): List<Initializer<*>> {
        val registeredClasses = taskList.mapTo(mutableSetOf()) { it.javaClass }
        val missingDeps =
            taskList
                .flatMap { it.dependencies() }
                .filterNot { it in registeredClasses }
                .distinct()
        check(missingDeps.isEmpty()) {
            "存在未注册的依赖: ${missingDeps.joinToString { it.simpleName }}"
        }

        val inDeCountMap = mutableMapOf<Initializer<*>, Int>()
        val zeroDeque = ArrayDeque<Initializer<*>>()
        val dependents = mutableMapOf<Class<*>, MutableList<Initializer<*>>>()

        buildDependencyGraph(taskList, inDeCountMap, zeroDeque, dependents)

        val sortedList = topologicalSort(inDeCountMap, zeroDeque, dependents)

        // 循环依赖检测
        check(sortedList.size == taskList.size) { "存在回环依赖" }

        return sortedList
    }

    /** 阶段1：计算入度并构建反向依赖图 */
    private fun buildDependencyGraph(
        taskList: List<Initializer<*>>,
        inDeCountMap: MutableMap<Initializer<*>, Int>,
        zeroDeque: ArrayDeque<Initializer<*>>,
        dependents: MutableMap<Class<*>, MutableList<Initializer<*>>>,
    ) {
        for (task in taskList) {
            val dependencies = task.dependencies()
            inDeCountMap[task] = dependencies.size

            dependencies.forEach { depClass ->
                dependents.getOrPut(depClass) { mutableListOf() }.add(task)
            }

            if (dependencies.isEmpty()) {
                zeroDeque.add(task)
            }
        }
    }

    /** 阶段2：拓扑排序 - 逐个处理零入度任务 */
    private fun topologicalSort(
        inDeCountMap: MutableMap<Initializer<*>, Int>,
        zeroDeque: ArrayDeque<Initializer<*>>,
        dependents: Map<Class<*>, List<Initializer<*>>>,
    ): List<Initializer<*>> {
        val sortedList = mutableListOf<Initializer<*>>()

        while (zeroDeque.isNotEmpty()) {
            val currentTask = zeroDeque.removeFirst()
            sortedList.add(currentTask)

            dependents[currentTask.javaClass]?.forEach { dependentTask ->
                val currentCount = inDeCountMap[dependentTask] ?: return@forEach
                val count = currentCount - 1
                inDeCountMap[dependentTask] = count

                if (count == 0) {
                    zeroDeque.add(dependentTask)
                }
            }
        }

        return sortedList
    }
}
