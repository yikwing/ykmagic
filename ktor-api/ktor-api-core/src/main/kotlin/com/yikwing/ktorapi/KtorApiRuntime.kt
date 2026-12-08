package com.yikwing.ktorapi

import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import io.ktor.http.ParametersBuilder
import io.ktor.http.appendEncodedPathSegments
import io.ktor.http.encodeURLPathPart
import io.ktor.http.encodedPath
import io.ktor.http.parseQueryString
import io.ktor.http.takeFrom

/**
 * Cross-platform path segment encoder used by generated code for `@Path` parameters.
 */
fun encodeKtorPathSegment(
    value: Any,
    encoded: Boolean = false,
): String {
    val raw = value.toString()
    return if (encoded) raw else raw.encodeURLPathPart()
}

/**
 * Resolves [baseUrl] and [path] onto this [HttpRequestBuilder].
 *
 * Rules:
 * - Full URL in [path] (`http://` or `https://`) overrides [baseUrl] and Ktor `DefaultRequest`.
 * - Non-empty [baseUrl] takes precedence over Ktor `DefaultRequest`, preserving any path prefix on [baseUrl]
 *   and any inline query string / fragment on [path].
 * - Empty [baseUrl] delegates to `url(path)` so Ktor's `DefaultRequest` base URL applies naturally.
 */
fun HttpRequestBuilder.applyKtorApiUrl(
    baseUrl: String,
    path: String,
) {
    if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
        url(path)
        return
    }
    if (baseUrl.isEmpty()) {
        if (path.isNotEmpty()) {
            url(path)
        }
        return
    }

    val fragmentIndex = path.indexOf('#')
    val beforeFragment = if (fragmentIndex >= 0) path.substring(0, fragmentIndex) else path
    val fragmentPart = if (fragmentIndex >= 0) path.substring(fragmentIndex + 1) else null

    val queryIndex = beforeFragment.indexOf('?')
    val pathPart = if (queryIndex >= 0) beforeFragment.substring(0, queryIndex) else beforeFragment
    val queryPart = if (queryIndex >= 0) beforeFragment.substring(queryIndex + 1) else null

    url {
        takeFrom(baseUrl)
        if (pathPart.isNotEmpty()) {
            if (pathPart.startsWith("/")) {
                encodedPath = pathPart
            } else {
                appendEncodedPathSegments(pathPart.split('/'))
            }
        }
        if (!queryPart.isNullOrEmpty()) {
            parameters.appendAll(parseQueryString(queryPart))
        }
        if (fragmentPart != null) {
            fragment = fragmentPart
        }
    }
}

/**
 * Sets a static header, replacing any existing `Content-Type` header (e.g. from `DefaultRequest`)
 * instead of creating duplicate `Content-Type` headers.
 */
fun HttpRequestBuilder.applyStaticHeader(
    name: String,
    value: String,
) {
    if (name.equals(HttpHeaders.ContentType, ignoreCase = true)) {
        headers[HttpHeaders.ContentType] = value
    } else {
        header(name, value)
    }
}

/** Appends a `@Query` parameter, skipping `null` and expanding `Iterable<*>`. */
fun HttpRequestBuilder.appendQueryParam(
    name: String,
    value: Any?,
) {
    when (value) {
        null -> Unit
        is Iterable<*> -> value.forEach { item -> if (item != null) parameter(name, item) }
        else -> parameter(name, value)
    }
}

/** Appends all non-null entries of a `@QueryMap` parameter. */
fun HttpRequestBuilder.appendQueryMap(values: Map<*, *>?) {
    values?.forEach { (key, value) ->
        if (key != null && value != null) {
            appendQueryParam(key.toString(), value)
        }
    }
}

/** Appends a dynamic `@Header` parameter when non-null, replacing `Content-Type` if specified. */
fun HttpRequestBuilder.appendHeaderParam(
    name: String,
    value: Any?,
) {
    if (value != null) {
        applyStaticHeader(name, value.toString())
    }
}

/** Appends all non-null entries of a `@HeaderMap` parameter. */
fun HttpRequestBuilder.appendHeaderMap(values: Map<*, *>?) {
    values?.forEach { (key, value) ->
        if (key != null && value != null) {
            appendHeaderParam(key.toString(), value)
        }
    }
}

/**
 * Sets a `FormDataContent` body and removes any inherited `Content-Type` header (such as
 * `application/json` from `DefaultRequest`) so Ktor sends `application/x-www-form-urlencoded`.
 */
fun HttpRequestBuilder.setFormBody(block: ParametersBuilder.() -> Unit) {
    headers.remove(HttpHeaders.ContentType)
    setBody(FormDataContent(Parameters.build(block)))
}

/** Appends a `@Field` form parameter, skipping `null` and expanding `Iterable<*>`. */
fun ParametersBuilder.appendFormField(
    name: String,
    value: Any?,
) {
    when (value) {
        null -> Unit
        is Iterable<*> -> value.forEach { item -> if (item != null) append(name, item.toString()) }
        else -> append(name, value.toString())
    }
}

/** Appends all non-null entries of a `@FieldMap` form parameter. */
fun ParametersBuilder.appendFormFieldMap(values: Map<*, *>?) {
    values?.forEach { (key, value) ->
        if (key != null && value != null) {
            appendFormField(key.toString(), value)
        }
    }
}
