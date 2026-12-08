package com.yikwing.ktorapi

/**
 * Marks a Kotlin interface for KSP2 Ktor client implementation generation.
 *
 * @property baseUrl Optional per-interface base URL (e.g. `"https://httpbin.org"`).
 * When empty, relative endpoint paths resolve against Ktor's `DefaultRequest` base URL.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class KtorApi(
    val baseUrl: String = "",
)

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
annotation class GET(
    val value: String = "",
)

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
annotation class POST(
    val value: String = "",
)

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
annotation class PUT(
    val value: String = "",
)

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
annotation class DELETE(
    val value: String = "",
)

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
annotation class PATCH(
    val value: String = "",
)

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
annotation class HEAD(
    val value: String = "",
)

/**
 * Adds static `"Name: Value"` headers to an interface or individual endpoint method.
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
annotation class Headers(
    vararg val value: String,
)

/**
 * Marks a method to send `@Field` / `@FieldMap` parameters as `application/x-www-form-urlencoded`.
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
annotation class FormUrlEncoded

/**
 * Replaces a `{name}` placeholder in the endpoint path.
 * When [value] is blank, the Kotlin parameter name is used.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class Path(
    val value: String = "",
    val encoded: Boolean = false,
)

/**
 * Appends a URL query parameter. `null` values are omitted; `Iterable<*>` values append each non-null item.
 * When [value] is blank, the Kotlin parameter name is used.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class Query(
    val value: String = "",
)

/**
 * Appends all non-null entries of a `Map<String, *>` as query parameters.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class QueryMap

/**
 * Adds a dynamic HTTP header. `null` values are omitted.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class Header(
    val value: String,
)

/**
 * Adds all non-null entries of a `Map<String, *>` as HTTP headers.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class HeaderMap

/**
 * Sets the serialized HTTP request body via Ktor's `setBody`.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class Body

/**
 * Adds a form field to a `@FormUrlEncoded` request. `null` values are omitted; `Iterable<*>` values append each non-null item.
 * When [value] is blank, the Kotlin parameter name is used.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class Field(
    val value: String = "",
)

/**
 * Adds all non-null entries of a `Map<String, *>` as form fields in a `@FormUrlEncoded` request.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class FieldMap

/**
 * Supplies the endpoint URL dynamically at call time, overriding the method annotation's path.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class Url
