package br.webmobi.dadospessoais.config

import org.springframework.aot.hint.MemberCategory
import org.springframework.aot.hint.RuntimeHints
import org.springframework.aot.hint.RuntimeHintsRegistrar
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.ImportRuntimeHints
import org.springframework.core.io.DefaultResourceLoader
import org.springframework.core.type.filter.AssignableTypeFilter
import org.springframework.core.type.classreading.MetadataReader
import org.springframework.core.type.classreading.MetadataReaderFactory

@Configuration
@ImportRuntimeHints(NativeHints::class)
class NativeHintsConfig

// Spring Boot AOT não registra automaticamente as classes internas do Hibernate 7.x
// que são instanciadas via reflexão em runtime. Seis padrões conhecidos:
//
//  1. JBoss Logging @MessageLogger — JpaLogger.<clinit> chama Class.forName("..._$logger")
//  2. StrategySelectorImpl — instancia implementações de estratégia via
//     getDeclaredConstructor().newInstance() (ColumnOrderingStrategy, naming strategies, etc.)
//  3. OrmAnnotationDescriptor.createUsage — chama getDeclaredConstructor(ModelsContext.class)
//     para cada classe em o.h.boot.models.annotations.internal (ex.: CacheAnnotation)
//  4. DialectOverridesAnnotationHelper.<clinit> — chama DialectOverride.getDeclaredClasses()
//     para montar o mapa annotation→override; sem DECLARED_CLASSES o mapa fica vazio e
//     qualquer entidade falha com "does not have an override form"
//  5. EventListenerGroupImpl.internalAppend — chama Array.newInstance(listenerType, size);
//     em native image, o tipo array (ex.: PreFlushEventListener[]) precisa de registro
//     independente do tipo elemento
//  6. SpringDoc WebFluxSupportConverter — converte Flux<T> → T[] ao gerar schema OpenAPI;
//     Jackson.ArrayType.construct chama Array.newInstance(T.class, 0) para cada DTO/entidade
class NativeHints : RuntimeHintsRegistrar {

    // Interfaces cujas implementações concretas são instanciadas por StrategySelectorImpl
    private val strategyInterfaces = listOf(
        "org.hibernate.boot.model.relational.ColumnOrderingStrategy",
        "org.hibernate.boot.model.naming.PhysicalNamingStrategy",
        "org.hibernate.boot.model.naming.ImplicitNamingStrategy",
        "org.hibernate.id.IdentifierGenerator",
        "org.hibernate.context.spi.CurrentSessionContext",
        "org.hibernate.engine.transaction.jta.platform.spi.JtaPlatform",
    )

    override fun registerHints(hints: RuntimeHints, classLoader: ClassLoader?) {
        val cl = classLoader ?: ClassLoader.getSystemClassLoader()

        // Padrão 1: classes *_$logger geradas pelo JBoss Logging para @MessageLogger
        scanByNameFilter(hints, cl, "org.hibernate") { it.endsWith("_\$logger") }

        // Padrão 2: implementações concretas das interfaces de estratégia do Hibernate
        strategyInterfaces.forEach { ifaceName ->
            try {
                val iface = Class.forName(ifaceName, false, cl)
                val scanner = newScanner(cl)
                scanner.addIncludeFilter(AssignableTypeFilter(iface))
                scanner.findCandidateComponents("org.hibernate")
                    .forEach { registerClass(hints, it.beanClassName!!, cl) }
            } catch (_: Exception) {}
        }

        // Padrão 3: proxies de anotação criados por OrmAnnotationDescriptor.createUsage via
        // getDeclaredConstructor(ModelsContext.class).newInstance() para cada anotação JPA/Hibernate
        scanByNameFilter(hints, cl, "org.hibernate.boot.models.annotations.internal") { true }

        // Padrão 4: type handlers do dialect PostgreSQL
        // Hibernate registra tipos JDBC customizados (PostgreSQLInetJdbcType, etc.) que são
        // carregados via Class.forName() durante a inicialização do dialect. Sem registro,
        // GraalVM lança ClassLoadingException para esses tipos.
        scanByNameFilter(hints, cl, "org.hibernate.dialect.type") { true }

        // Padrão 5: DialectOverride e suas anotações internas
        // DialectOverridesAnnotationHelper.<clinit> chama DialectOverride.getDeclaredClasses()
        // para montar o mapa @SQLInsert → @DialectOverride.SQLInsert etc. Sem DECLARED_CLASSES
        // getDeclaredClasses() retorna array vazio em native image.
        try {
            val dialectOverride = Class.forName("org.hibernate.annotations.DialectOverride", false, cl)
            hints.reflection().registerType(dialectOverride, MemberCategory.DECLARED_CLASSES)
            dialectOverride.declaredClasses.forEach { inner ->
                registerClass(hints, inner.name, cl)
            }
        } catch (_: Exception) {}

        // Padrão 5: tipos array dos event listeners do Hibernate
        // EventListenerGroupImpl.internalAppend chama Array.newInstance(listenerType, size).
        // Em native image, registrar PreFlushEventListener não registra PreFlushEventListener[];
        // o tipo array precisa de entrada própria em reachability metadata.
        // NOTA: newScanner usa ClassPathScanningCandidateComponentProvider cujo
        // isCandidateComponent(AnnotatedBeanDefinition) rejeita interfaces por padrão.
        // newScannerWithInterfaces sobrescreve esse método para incluí-las.
        val listenerScanner = newScannerWithInterfaces(cl)
        listenerScanner.addIncludeFilter { reader, _ ->
            reader.classMetadata.className.endsWith("EventListener")
        }
        listenerScanner.findCandidateComponents("org.hibernate.event.spi").forEach { bd ->
            try {
                registerClass(hints, bd.beanClassName!!, cl)
                hints.reflection().registerType(
                    Class.forName("[L${bd.beanClassName!!};", false, cl)
                )
            } catch (_: Exception) {}
        }

        // Padrão 6: tipos array dos DTOs e entidades da aplicação
        // SpringDoc WebFluxSupportConverter converte Flux<T> → T[] para gerar schema OpenAPI.
        // Jackson chama Array.newInstance(T.class, 0) em ArrayType.construct para cada tipo
        // retornado pelos endpoints; o tipo array precisa de registro separado.
        for (pkg in listOf("br.webmobi.dadospessoais.dto", "br.webmobi.dadospessoais.entity", "br.webmobi.dadospessoais.model")) {
            val appScanner = newScanner(cl)
            appScanner.addIncludeFilter { _, _ -> true }
            appScanner.findCandidateComponents(pkg).forEach { bd ->
                try {
                    registerClass(hints, bd.beanClassName!!, cl)
                    hints.reflection().registerType(
                        Class.forName("[L${bd.beanClassName!!};", false, cl)
                    )
                } catch (_: Exception) {}
            }
        }

        // Padrão 7: interfaces de repository R2DBC
        // Spring Data inspeciona os métodos das interfaces (getParameters(), getName()) durante
        // a criação do proxy em native image. GraalVM só inclui nomes de parâmetros no binário
        // nativo para classes registradas no reflection config — sem registro, Parameter.getName()
        // lança MissingReflectionRegistrationError mesmo com bytecode compilado com -java-parameters.
        val repoScanner = newScannerWithInterfaces(cl)
        repoScanner.addIncludeFilter { _, _ -> true }
        repoScanner.findCandidateComponents("br.webmobi.dadospessoais.repository").forEach { bd ->
            try {
                registerClass(hints, bd.beanClassName!!, cl)
            } catch (_: Exception) {}
        }

        // Padrão 8: reflexão sobre classes JDK de reflexão (java.lang.reflect.*)
        // Spring Data Commons invoca Executable.getParameters() e Parameter.getName()
        // via Method.invoke() (reflexão sobre reflexão) em vez de chamadas diretas.
        // Em GraalVM native image, mesmo métodos de classes JDK precisam estar no
        // reflection config — sem registro, Method.invoke() lança
        // "Cannot reflectively invoke method" (para getParameters) ou
        // NoSuchMethodException (para getName).
        for (jdkClass in listOf(
            java.lang.reflect.Executable::class.java,   // getParameters()
            java.lang.reflect.Parameter::class.java     // getName(), getType(), getAnnotations()
        )) {
            try {
                hints.reflection().registerType(jdkClass, MemberCategory.INVOKE_PUBLIC_METHODS)
            } catch (_: Exception) {}
        }
    }

    private fun scanByNameFilter(
        hints: RuntimeHints,
        classLoader: ClassLoader,
        basePackage: String,
        predicate: (String) -> Boolean
    ) {
        val scanner = newScanner(classLoader)
        scanner.addIncludeFilter { reader: MetadataReader, _: MetadataReaderFactory ->
            predicate(reader.classMetadata.className)
        }
        scanner.findCandidateComponents(basePackage)
            .forEach { registerClass(hints, it.beanClassName!!, classLoader) }
    }

    private fun newScanner(classLoader: ClassLoader) =
        ClassPathScanningCandidateComponentProvider(false).also {
            it.resourceLoader = DefaultResourceLoader(classLoader)
        }

    // ClassPathScanningCandidateComponentProvider.isCandidateComponent(AnnotatedBeanDefinition)
    // rejeita interfaces e classes abstratas por padrão (aceita apenas classes concretas).
    // Esta variante sobrescreve esse comportamento para retornar todos os tipos — necessário
    // para escanear interfaces de event listeners do Hibernate (Padrão 5).
    private fun newScannerWithInterfaces(classLoader: ClassLoader) =
        object : ClassPathScanningCandidateComponentProvider(false) {
            override fun isCandidateComponent(beanDefinition: AnnotatedBeanDefinition): Boolean = true
        }.also {
            it.resourceLoader = DefaultResourceLoader(classLoader)
        }

    private fun registerClass(hints: RuntimeHints, className: String, classLoader: ClassLoader) {
        try {
            hints.reflection().registerType(
                Class.forName(className, false, classLoader),
                MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_PUBLIC_METHODS
            )
        } catch (_: Exception) {}
    }
}
