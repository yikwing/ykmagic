package com.yikwing.ktorapi.ksp

import com.google.devtools.ksp.getAllSuperTypes
import com.google.devtools.ksp.isAbstract
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSAnnotation
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSFunctionDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.KSTypeAlias
import com.google.devtools.ksp.symbol.KSValueParameter
import com.google.devtools.ksp.symbol.Modifier
import com.squareup.kotlinpoet.ksp.toClassName
import com.squareup.kotlinpoet.ksp.toTypeName

internal object ApiParser {
    private const val PKG = "com.yikwing.ktorapi"
    const val KTOR_API_FQN = "$PKG.KtorApi"

    private const val HEADERS_FQN = "$PKG.Headers"
    private const val FORM_URL_ENCODED_FQN = "$PKG.FormUrlEncoded"
    private const val PATH_FQN = "$PKG.Path"
    private const val QUERY_FQN = "$PKG.Query"
    private const val QUERY_MAP_FQN = "$PKG.QueryMap"
    private const val HEADER_FQN = "$PKG.Header"
    private const val HEADER_MAP_FQN = "$PKG.HeaderMap"
    private const val BODY_FQN = "$PKG.Body"
    private const val FIELD_FQN = "$PKG.Field"
    private const val FIELD_MAP_FQN = "$PKG.FieldMap"
    private const val URL_FQN = "$PKG.Url"

    private const val HTTP_RESPONSE_FQN = "io.ktor.client.statement.HttpResponse"

    private val VERB_ANNOTATIONS =
        mapOf(
            "$PKG.GET" to HttpVerb.GET,
            "$PKG.POST" to HttpVerb.POST,
            "$PKG.PUT" to HttpVerb.PUT,
            "$PKG.DELETE" to HttpVerb.DELETE,
            "$PKG.PATCH" to HttpVerb.PATCH,
            "$PKG.HEAD" to HttpVerb.HEAD,
        )

    private val PARAM_ANNOTATIONS =
        setOf(
            PATH_FQN,
            QUERY_FQN,
            QUERY_MAP_FQN,
            HEADER_FQN,
            HEADER_MAP_FQN,
            BODY_FQN,
            FIELD_FQN,
            FIELD_MAP_FQN,
            URL_FQN,
        )

    private val PLACEHOLDER_REGEX = Regex("\\{([^}]+)}")

    fun parse(
        declaration: KSClassDeclaration,
        logger: KSPLogger,
    ): ApiSpec? {
        var valid = true
        fun fail(
            message: String,
            symbol: KSAnnotated = declaration,
        ) {
            logger.error(message, symbol)
            valid = false
        }

        if (declaration.classKind != ClassKind.INTERFACE) {
            fail("@KtorApi can only be applied to an interface.")
            return null
        }
        if (declaration.parentDeclaration != null) {
            fail("@KtorApi interface must be top-level.")
            return null
        }
        if (Modifier.PRIVATE in declaration.modifiers) {
            fail("@KtorApi interface cannot be private.")
            return null
        }
        if (declaration.typeParameters.isNotEmpty()) {
            fail("@KtorApi interface cannot declare type parameters.")
            return null
        }

        val originatingFile =
            declaration.containingFile ?: run {
                fail("@KtorApi interface must belong to a source file.")
                return null
            }

        val ktorApiAnn = declaration.findAnnotation(KTOR_API_FQN) ?: return null
        val baseUrl = ktorApiAnn.stringArg("baseUrl").trim()
        if (
            baseUrl.isNotEmpty() &&
            !baseUrl.startsWith("http://", ignoreCase = true) &&
            !baseUrl.startsWith("https://", ignoreCase = true)
        ) {
            fail("@KtorApi baseUrl '$baseUrl' must start with http:// or https://.")
        }
        val classHeaders = parseHeaders(declaration, ::fail)
        val containingType = declaration.asStarProjectedType()

        val abstractProperties = declaration.getAllProperties().filter { it.isAbstract() }.toList()
        if (abstractProperties.isNotEmpty()) {
            abstractProperties.forEach { prop ->
                fail("@KtorApi interface cannot declare abstract property '${prop.simpleName.asString()}'.", prop)
            }
        }

        val originatingFiles =
            buildList {
                add(originatingFile)
                declaration.getAllSuperTypes().forEach { superType ->
                    superType.declaration.containingFile?.let { file ->
                        if (file !in this) add(file)
                    }
                }
            }

        val abstractMethods =
            declaration
                .getAllFunctions()
                .filter { it.isAbstract }
                .filterNot { isAnyMethod(it) }
                .toList()

        val methods =
            abstractMethods.mapNotNull { function ->
                parseMethod(function, containingType, ::fail)
            }

        if (!valid) return null

        return ApiSpec(
            packageName = declaration.packageName.asString(),
            interfaceName = declaration.simpleName.asString(),
            interfaceClassName = declaration.toClassName(),
            isInternal = Modifier.INTERNAL in declaration.modifiers,
            baseUrl = baseUrl,
            classHeaders = classHeaders,
            methods = methods,
            originatingFiles = originatingFiles,
        )
    }

    private fun parseMethod(
        function: KSFunctionDeclaration,
        containingType: KSType,
        fail: (String, KSAnnotated) -> Unit,
    ): MethodSpec? {
        var methodValid = true
        fun methodFail(
            message: String,
            symbol: KSAnnotated = function,
        ) {
            fail(message, symbol)
            methodValid = false
        }

        if (Modifier.SUSPEND !in function.modifiers) {
            methodFail("@KtorApi endpoint '${function.simpleName.asString()}' must be a suspend function.")
        }
        if (function.typeParameters.isNotEmpty()) {
            methodFail("@KtorApi endpoint '${function.simpleName.asString()}' cannot declare method type parameters.")
        }

        val verbMatches =
            function.annotations.mapNotNull { ann ->
                val fqn = ann.annotationType.resolve().declaration.qualifiedName?.asString()
                val verb = VERB_ANNOTATIONS[fqn] ?: return@mapNotNull null
                verb to ann
            }.toList()

        if (verbMatches.size != 1) {
            methodFail(
                "@KtorApi endpoint '${function.simpleName.asString()}' must have exactly one HTTP method annotation " +
                    "(@GET, @POST, @PUT, @DELETE, @PATCH, or @HEAD).",
            )
            return null
        }

        val (verb, verbAnn) = verbMatches.single()
        val path = verbAnn.stringArg("value").trim()
        val staticHeaders = parseHeaders(function, ::methodFail)
        val formUrlEncoded = function.findAnnotation(FORM_URL_ENCODED_FQN) != null

        if (formUrlEncoded && !verb.allowsBody) {
            methodFail("@FormUrlEncoded cannot be used with @${verb.name}.")
        }

        val memberType = function.asMemberOf(containingType)
        val params =
            function.parameters.mapIndexedNotNull { index, param ->
                val resolvedParamType = memberType.parameterTypes.getOrNull(index) ?: param.type.resolve()
                parseParameter(param, resolvedParamType, ::methodFail)
            }

        validateMethodBindings(
            function = function,
            verb = verb,
            path = path,
            formUrlEncoded = formUrlEncoded,
            params = params,
            fail = ::methodFail,
        )

        val resolvedReturn = memberType.returnType ?: function.returnType?.resolve()
        if (resolvedReturn == null || resolvedReturn.isError) {
            methodFail("Unable to resolve return type for '${function.simpleName.asString()}'.")
            return null
        }
        val unwrappedReturn = resolvedReturn.unwrapTypeAlias()
        val returnFqn = unwrappedReturn.declaration.qualifiedName?.asString()
        val returnKind =
            when {
                returnFqn == "kotlin.Unit" && !unwrappedReturn.isMarkedNullable -> ReturnKind.UNIT
                returnFqn == HTTP_RESPONSE_FQN && !unwrappedReturn.isMarkedNullable -> ReturnKind.HTTP_RESPONSE
                else -> ReturnKind.DESERIALIZED
            }

        if (verb == HttpVerb.HEAD && returnKind == ReturnKind.DESERIALIZED) {
            methodFail("@HEAD endpoint '${function.simpleName.asString()}' must return Unit or HttpResponse.")
        }

        if (!methodValid) return null

        return MethodSpec(
            name = function.simpleName.asString(),
            verb = verb,
            path = path,
            staticHeaders = staticHeaders,
            formUrlEncoded = formUrlEncoded,
            parameters = params,
            returnType = resolvedReturn.toTypeName(),
            returnKind = returnKind,
        )
    }

    private fun parseParameter(
        param: KSValueParameter,
        resolvedType: KSType,
        fail: (String, KSAnnotated) -> Unit,
    ): ParamSpec? {
        val paramName =
            param.name?.asString() ?: run {
                fail("Unnamed parameter is not supported.", param)
                return null
            }

        if (param.isVararg) {
            fail("vararg parameter '$paramName' is not supported; use List<T> instead.", param)
            return null
        }

        val matched =
            param.annotations.mapNotNull { ann ->
                val fqn = ann.annotationType.resolve().declaration.qualifiedName?.asString()
                if (fqn in PARAM_ANNOTATIONS) fqn!! to ann else null
            }.toList()

        if (matched.size != 1) {
            fail(
                "Parameter '$paramName' must have exactly one KtorApi annotation " +
                    "(@Path, @Query, @QueryMap, @Header, @HeaderMap, @Body, @Field, @FieldMap, or @Url).",
                param,
            )
            return null
        }

        if (resolvedType.isError) {
            fail("Unable to resolve type of parameter '$paramName'.", param)
            return null
        }

        val (fqn, ann) = matched.single()
        val binding: ParamBinding =
            when (fqn) {
                PATH_FQN -> {
                    if (resolvedType.isMarkedNullable) {
                        fail("@Path parameter '$paramName' cannot be nullable.", param)
                    }
                    val key = ann.stringArg("value").ifBlank { paramName }
                    val encoded = ann.boolArg("encoded")
                    ParamBinding.Path(key = key, encoded = encoded)
                }

                QUERY_FQN -> {
                    val key = ann.stringArg("value").ifBlank { paramName }
                    ParamBinding.Query(key = key)
                }

                QUERY_MAP_FQN -> {
                    validateStringKeyMap(resolvedType, "@QueryMap", paramName, param, fail)
                    ParamBinding.QueryMap
                }

                HEADER_FQN -> {
                    val key = ann.stringArg("value").trim()
                    if (key.isEmpty()) {
                        fail("@Header on parameter '$paramName' must specify a non-blank header name.", param)
                    }
                    ParamBinding.Header(key = key)
                }

                HEADER_MAP_FQN -> {
                    validateStringKeyMap(resolvedType, "@HeaderMap", paramName, param, fail)
                    ParamBinding.HeaderMap
                }

                BODY_FQN -> ParamBinding.Body

                FIELD_FQN -> {
                    val key = ann.stringArg("value").ifBlank { paramName }
                    ParamBinding.Field(key = key)
                }

                FIELD_MAP_FQN -> {
                    validateStringKeyMap(resolvedType, "@FieldMap", paramName, param, fail)
                    ParamBinding.FieldMap
                }

                URL_FQN -> {
                    val unwrapped = resolvedType.unwrapTypeAlias()
                    val typeFqn = unwrapped.declaration.qualifiedName?.asString()
                    if (typeFqn != "kotlin.String" || unwrapped.isMarkedNullable) {
                        fail("@Url parameter '$paramName' must be a non-nullable String.", param)
                    }
                    ParamBinding.Url
                }

                else -> return null
            }

        return ParamSpec(
            name = paramName,
            type = resolvedType.toTypeName(),
            isNullable = resolvedType.isMarkedNullable,
            binding = binding,
        )
    }

    private fun validateMethodBindings(
        function: KSFunctionDeclaration,
        verb: HttpVerb,
        path: String,
        formUrlEncoded: Boolean,
        params: List<ParamSpec>,
        fail: (String, KSAnnotated) -> Unit,
    ) {
        val urlParams = params.filter { it.binding is ParamBinding.Url }
        if (urlParams.size > 1) {
            fail("Endpoint '${function.simpleName.asString()}' can have at most one @Url parameter.", function)
        }
        if (urlParams.isNotEmpty() && path.isNotEmpty()) {
            fail("Endpoint '${function.simpleName.asString()}' cannot specify both a path in @${verb.name} and a @Url parameter.", function)
        }

        val pathParams = params.mapNotNull { it.binding as? ParamBinding.Path }
        val duplicatePaths = pathParams.groupingBy { it.key }.eachCount().filterValues { it > 1 }.keys
        if (duplicatePaths.isNotEmpty()) {
            fail("Duplicate @Path parameter name(s): ${duplicatePaths.joinToString()}", function)
        }
        if (urlParams.isNotEmpty() && pathParams.isNotEmpty()) {
            fail("@Path cannot be used together with @Url.", function)
        }

        val pathPart = path.substringBefore('#').substringBefore('?')
        val strippedBraces = PLACEHOLDER_REGEX.replace(pathPart, "")
        if ('{' in strippedBraces || '}' in strippedBraces) {
            fail("Malformed path placeholder brace in '$path'.", function)
        }
        val placeholders = PLACEHOLDER_REGEX.findAll(pathPart).map { it.groupValues[1] }.toSet()
        val providedPathKeys = pathParams.map { it.key }.toSet()

        val missingParams = placeholders - providedPathKeys
        if (missingParams.isNotEmpty()) {
            fail(
                "Path placeholder(s) {${missingParams.joinToString("}, {")}} in '$path' have no matching @Path parameter.",
                function,
            )
        }
        val unusedPaths = providedPathKeys - placeholders
        if (unusedPaths.isNotEmpty()) {
            fail(
                "@Path parameter(s) ${unusedPaths.joinToString()} not found in endpoint path '$path'.",
                function,
            )
        }

        val bodyParams = params.filter { it.binding is ParamBinding.Body }
        if (bodyParams.size > 1) {
            fail("Endpoint '${function.simpleName.asString()}' can have at most one @Body parameter.", function)
        }
        if (bodyParams.isNotEmpty() && !verb.allowsBody) {
            fail("@Body cannot be used with @${verb.name}.", function)
        }
        if (bodyParams.isNotEmpty() && formUrlEncoded) {
            fail("@Body cannot be combined with @FormUrlEncoded.", function)
        }

        val hasFormFields = params.any { it.binding is ParamBinding.Field || it.binding is ParamBinding.FieldMap }
        if (hasFormFields && !formUrlEncoded) {
            fail("@Field and @FieldMap require @FormUrlEncoded on '${function.simpleName.asString()}'.", function)
        }
        if (formUrlEncoded && !hasFormFields) {
            fail("@FormUrlEncoded requires at least one @Field or @FieldMap parameter.", function)
        }
    }

    private fun validateStringKeyMap(
        type: KSType,
        annotationLabel: String,
        paramName: String,
        param: KSValueParameter,
        fail: (String, KSAnnotated) -> Unit,
    ) {
        val unwrapped = type.unwrapTypeAlias()
        val fqn = unwrapped.declaration.qualifiedName?.asString()
        val isMap = fqn == "kotlin.collections.Map" || fqn == "kotlin.collections.MutableMap"
        val keyType = unwrapped.arguments.firstOrNull()?.type?.resolve()?.unwrapTypeAlias()
        val keyIsString = keyType?.declaration?.qualifiedName?.asString() == "kotlin.String" && !keyType.isMarkedNullable
        if (!isMap || !keyIsString) {
            fail("$annotationLabel parameter '$paramName' must be a Map<String, *>.", param)
        }
    }

    private fun KSType.unwrapTypeAlias(): KSType {
        var current = this
        var nullable = isMarkedNullable
        while (current.declaration is KSTypeAlias) {
            current = (current.declaration as KSTypeAlias).type.resolve()
            nullable = nullable || current.isMarkedNullable
        }
        return if (nullable && !current.isMarkedNullable) current.makeNullable() else current
    }

    private fun parseHeaders(
        annotated: KSAnnotated,
        fail: (String, KSAnnotated) -> Unit,
    ): List<StaticHeader> {
        val headersAnn = annotated.findAnnotation(HEADERS_FQN) ?: return emptyList()
        val raw =
            (headersAnn.arguments.firstOrNull { it.name?.asString() == "value" }?.value as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty()

        return raw.mapNotNull { entry ->
            val colon = entry.indexOf(':')
            if (colon <= 0) {
                fail("@Headers entry '$entry' must be in 'Name: Value' format.", annotated)
                null
            } else {
                val name = entry.substring(0, colon).trim()
                val value = entry.substring(colon + 1).trim()
                if (name.isEmpty()) {
                    fail("@Headers entry '$entry' has an empty header name.", annotated)
                    null
                } else {
                    StaticHeader(name = name, value = value)
                }
            }
        }
    }

    private fun isAnyMethod(function: KSFunctionDeclaration): Boolean {
        val name = function.simpleName.asString()
        val arity = function.parameters.size
        return (name == "equals" && arity == 1) ||
            (name == "hashCode" && arity == 0) ||
            (name == "toString" && arity == 0)
    }

    private fun KSAnnotated.findAnnotation(fqn: String): KSAnnotation? =
        annotations.firstOrNull { it.annotationType.resolve().declaration.qualifiedName?.asString() == fqn }

    private fun KSAnnotation.stringArg(name: String): String =
        arguments.firstOrNull { it.name?.asString() == name }?.value as? String ?: ""

    private fun KSAnnotation.boolArg(name: String): Boolean =
        arguments.firstOrNull { it.name?.asString() == name }?.value as? Boolean ?: false
}
