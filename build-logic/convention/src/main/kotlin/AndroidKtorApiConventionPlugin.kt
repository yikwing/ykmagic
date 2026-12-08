import com.google.devtools.ksp.gradle.KspExtension
import com.yikwing.ykmagic.libs
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

class AndroidKtorApiConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.google.devtools.ksp")

            dependencies {
                add("implementation", libs.findLibrary("ktor-api-core").get())
                add("ksp", libs.findLibrary("ktor-api-ksp").get())
            }

            // 通用处理器保持零 DI 耦合；当模块同时启用 Koin Compiler Plugin 时，
            // 自动为生成的 *ApiImpl 附加 @Singleton 以便 @ComponentScan 发现并通过 strictSafety 校验。
            pluginManager.withPlugin("io.insert-koin.compiler.plugin") {
                extensions.configure<KspExtension> {
                    arg("ktorApi.implAnnotation", "org.koin.core.annotation.Singleton")
                }
            }
        }
    }
}
