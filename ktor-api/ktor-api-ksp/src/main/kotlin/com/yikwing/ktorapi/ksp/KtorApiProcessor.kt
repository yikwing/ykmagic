package com.yikwing.ktorapi.ksp

import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.validate
import com.squareup.kotlinpoet.ClassName

class KtorApiProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor {
        val rawAnnotations =
            environment.options[OPTION_IMPL_ANNOTATION]
                .orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }

        val annotations =
            rawAnnotations.mapNotNull { fqn ->
                runCatching { ClassName.bestGuess(fqn) }
                    .onFailure {
                        environment.logger.error(
                            "Invalid KSP option '$OPTION_IMPL_ANNOTATION' entry '$fqn': expected a fully-qualified class name.",
                        )
                    }.getOrNull()
            }

        val rawVisibility = environment.options[OPTION_IMPL_VISIBILITY]?.trim().orEmpty()
        val implPublic =
            when {
                rawVisibility.isEmpty() || rawVisibility.equals("internal", ignoreCase = true) -> false
                rawVisibility.equals("public", ignoreCase = true) -> true
                else -> {
                    environment.logger.error(
                        "Invalid KSP option '$OPTION_IMPL_VISIBILITY' value '$rawVisibility': expected 'internal' or 'public'.",
                    )
                    false
                }
            }

        return KtorApiProcessor(
            codeGenerator = environment.codeGenerator,
            logger = environment.logger,
            options =
                ProcessorOptions(
                    implAnnotations = annotations,
                    implPublic = implPublic,
                ),
        )
    }

    companion object {
        const val OPTION_IMPL_ANNOTATION = "ktorApi.implAnnotation"
        const val OPTION_IMPL_VISIBILITY = "ktorApi.implVisibility"
    }
}

internal class KtorApiProcessor(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger,
    private val options: ProcessorOptions,
) : SymbolProcessor {
    override fun process(resolver: Resolver): List<KSAnnotated> {
        val symbols = resolver.getSymbolsWithAnnotation(ApiParser.KTOR_API_FQN)
        val deferred = mutableListOf<KSAnnotated>()

        for (symbol in symbols) {
            if (!symbol.validate(apiFeatures = apiFeatures)) {
                deferred += symbol
                continue
            }
            val declaration = symbol as? KSClassDeclaration
            if (declaration == null) {
                logger.error("@KtorApi can only be applied to an interface.", symbol)
                continue
            }
            val spec = ApiParser.parse(declaration, logger) ?: continue
            ApiEmitter.emit(spec, options, codeGenerator)
        }

        return deferred
    }
}
