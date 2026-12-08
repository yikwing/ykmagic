package com.yikwing.ktorapi.ksp

import com.google.devtools.ksp.symbol.KSFile
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.TypeName

internal data class ProcessorOptions(
    val implAnnotations: List<ClassName>,
    val implPublic: Boolean,
)

internal data class ApiSpec(
    val packageName: String,
    val interfaceName: String,
    val interfaceClassName: ClassName,
    val isInternal: Boolean,
    val baseUrl: String,
    val classHeaders: List<StaticHeader>,
    val methods: List<MethodSpec>,
    val originatingFiles: List<KSFile>,
)

internal data class StaticHeader(
    val name: String,
    val value: String,
)

internal enum class HttpVerb(
    val ktorName: String,
    val allowsBody: Boolean,
) {
    GET("Get", allowsBody = false),
    POST("Post", allowsBody = true),
    PUT("Put", allowsBody = true),
    DELETE("Delete", allowsBody = true),
    PATCH("Patch", allowsBody = true),
    HEAD("Head", allowsBody = false),
}

internal enum class ReturnKind {
    UNIT,
    HTTP_RESPONSE,
    DESERIALIZED,
}

internal data class MethodSpec(
    val name: String,
    val verb: HttpVerb,
    val path: String,
    val staticHeaders: List<StaticHeader>,
    val formUrlEncoded: Boolean,
    val parameters: List<ParamSpec>,
    val returnType: TypeName,
    val returnKind: ReturnKind,
)

internal data class ParamSpec(
    val name: String,
    val type: TypeName,
    val isNullable: Boolean,
    val binding: ParamBinding,
)

internal sealed interface ParamBinding {
    data class Path(
        val key: String,
        val encoded: Boolean,
    ) : ParamBinding

    data class Query(
        val key: String,
    ) : ParamBinding

    data object QueryMap : ParamBinding

    data class Header(
        val key: String,
    ) : ParamBinding

    data object HeaderMap : ParamBinding

    data object Body : ParamBinding

    data class Field(
        val key: String,
    ) : ParamBinding

    data object FieldMap : ParamBinding

    data object Url : ParamBinding
}
