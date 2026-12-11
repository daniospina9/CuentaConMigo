package com.example.cuentaconmigo.domain.usecase

import java.lang.reflect.Proxy

/**
 * Builds a fake of [T] where only the methods named in [handlers] are implemented.
 * Any other call fails the test, which keeps fakes tiny for wide repository interfaces.
 */
internal inline fun <reified T : Any> fakeOf(handlers: Map<String, (Array<Any?>) -> Any?>): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
        val handler = handlers[method.name.substringBefore('-')]
            ?: error("Unexpected call to ${T::class.java.simpleName}.${method.name}")
        handler(args ?: emptyArray())
    } as T
