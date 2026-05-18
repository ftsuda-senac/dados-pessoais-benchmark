package br.webmobi.dadospessoais.config;

import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

import br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO;
import br.webmobi.dadospessoais.dto.PessoaRequestDTO;
import br.webmobi.dadospessoais.dto.PessoaResponseDTO;
import br.webmobi.dadospessoais.dto.PessoaUpdateDTO;
import br.webmobi.dadospessoais.entity.Conhecimento;
import br.webmobi.dadospessoais.entity.Pessoa;
import br.webmobi.dadospessoais.model.ConhecimentoModel;
import br.webmobi.dadospessoais.model.PessoaConhecimentoModel;
import br.webmobi.dadospessoais.model.PessoaModel;

import java.util.List;

@Configuration
@ImportRuntimeHints(NativeHintsConfig.class)
@RegisterReflectionForBinding({
    PessoaResponseDTO.class,
    PessoaRequestDTO.class,
    PessoaUpdateDTO.class,
    ConhecimentoResponseDTO.class,
    Pessoa.class,
    Conhecimento.class,
    PessoaModel.class,
    ConhecimentoModel.class,
    PessoaConhecimentoModel.class
})
public class NativeHintsConfig implements RuntimeHintsRegistrar {

    private static final List<String> STRATEGY_INTERFACES = List.of(
        "org.hibernate.boot.model.relational.ColumnOrderingStrategy",
        "org.hibernate.boot.model.naming.PhysicalNamingStrategy",
        "org.hibernate.boot.model.naming.ImplicitNamingStrategy",
        "org.hibernate.id.IdentifierGenerator",
        "org.hibernate.context.spi.CurrentSessionContext",
        "org.hibernate.engine.transaction.jta.platform.spi.JtaPlatform"
    );

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        ClassLoader cl = classLoader != null ? classLoader : ClassLoader.getSystemClassLoader();

        // 1. JBoss Logging logger classes in org.hibernate
        var scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                return true;
            }
        };
        scanner.addIncludeFilter((metadataReader, factory) ->
            metadataReader.getClassMetadata().getClassName().endsWith("_$logger"));
        try {
            for (var bd : scanner.findCandidateComponents("org.hibernate")) {
                hints.reflection().registerTypeIfPresent(cl, bd.getBeanClassName(),
                    MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                    MemberCategory.INVOKE_PUBLIC_METHODS);
            }
        } catch (Exception ignored) {}

        // 2. Strategy selector implementations
        for (var iface : STRATEGY_INTERFACES) {
            var implScanner = new ClassPathScanningCandidateComponentProvider(false) {
                @Override
                protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                    return true;
                }
            };
            implScanner.addIncludeFilter((metadataReader, factory) -> {
                try {
                    var superNames = metadataReader.getClassMetadata().getInterfaceNames();
                    for (var s : superNames) {
                        if (s.equals(iface)) return true;
                    }
                } catch (Exception ignored) {}
                return false;
            });
            try {
                for (var bd : implScanner.findCandidateComponents("org.hibernate")) {
                    hints.reflection().registerTypeIfPresent(cl, bd.getBeanClassName(),
                        MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                        MemberCategory.INVOKE_PUBLIC_METHODS);
                }
            } catch (Exception ignored) {}
        }

        // 3. OrmAnnotationDescriptor internal classes
        try {
            var annotScanner = new ClassPathScanningCandidateComponentProvider(false) {
                @Override
                protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                    return true;
                }
            };
            annotScanner.addIncludeFilter((metadataReader, factory) -> true);
            for (var bd : annotScanner.findCandidateComponents(
                    "org.hibernate.boot.models.annotations.internal")) {
                hints.reflection().registerTypeIfPresent(cl, bd.getBeanClassName(),
                    MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                    MemberCategory.INVOKE_PUBLIC_METHODS,
                    MemberCategory.DECLARED_FIELDS);
            }
        } catch (Exception ignored) {}

        // 4. PostgreSQL dialect type handlers
        //    Hibernate loads JDBC type classes (PostgreSQLInetJdbcType, etc.) via Class.forName()
        //    during dialect initialization. Without registration, GraalVM throws ClassLoadingException.
        try {
            var dialectTypeScanner = new ClassPathScanningCandidateComponentProvider(false) {
                @Override
                protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                    return true;
                }
            };
            dialectTypeScanner.addIncludeFilter((metadataReader, factory) -> true);
            for (var bd : dialectTypeScanner.findCandidateComponents("org.hibernate.dialect.type")) {
                hints.reflection().registerTypeIfPresent(cl, bd.getBeanClassName(),
                    MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                    MemberCategory.INVOKE_PUBLIC_METHODS);
            }
        } catch (Exception ignored) {}

        // 5. DialectOverride declared classes
        hints.reflection().registerTypeIfPresent(cl,
            "org.hibernate.dialect.DialectOverride",
            MemberCategory.DECLARED_CLASSES);

        // 5. Array types for event listener classes
        var listenerClasses = List.of(
            "org.hibernate.event.spi.AutoFlushEventListener",
            "org.hibernate.event.spi.ClearEventListener",
            "org.hibernate.event.spi.DeleteEventListener",
            "org.hibernate.event.spi.DirtyCheckEventListener",
            "org.hibernate.event.spi.EvictEventListener",
            "org.hibernate.event.spi.FlushEntityEventListener",
            "org.hibernate.event.spi.FlushEventListener",
            "org.hibernate.event.spi.InitializeCollectionEventListener",
            "org.hibernate.event.spi.LoadEventListener",
            "org.hibernate.event.spi.LockEventListener",
            "org.hibernate.event.spi.MergeEventListener",
            "org.hibernate.event.spi.PersistEventListener",
            "org.hibernate.event.spi.PostCollectionRecreateEventListener",
            "org.hibernate.event.spi.PostCollectionRemoveEventListener",
            "org.hibernate.event.spi.PostCollectionUpdateEventListener",
            "org.hibernate.event.spi.PostDeleteEventListener",
            "org.hibernate.event.spi.PostInsertEventListener",
            "org.hibernate.event.spi.PostLoadEventListener",
            "org.hibernate.event.spi.PostUpdateEventListener",
            "org.hibernate.event.spi.PreCollectionRecreateEventListener",
            "org.hibernate.event.spi.PreCollectionRemoveEventListener",
            "org.hibernate.event.spi.PreCollectionUpdateEventListener",
            "org.hibernate.event.spi.PreDeleteEventListener",
            "org.hibernate.event.spi.PreInsertEventListener",
            "org.hibernate.event.spi.PreLoadEventListener",
            "org.hibernate.event.spi.PreUpdateEventListener",
            "org.hibernate.event.spi.RefreshEventListener",
            "org.hibernate.event.spi.ReplicateEventListener",
            "org.hibernate.event.spi.ResolveNaturalIdEventListener",
            "org.hibernate.event.spi.SaveOrUpdateEventListener"
        );
        for (var className : listenerClasses) {
            hints.reflection().registerTypeIfPresent(cl, className + "[]",
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS);
        }

        // 6. JDK reflection classes — Spring Data Commons invokes Executable.getParameters()
        //    and Parameter.getName() via Method.invoke() rather than direct calls. In GraalVM
        //    native images, even JDK class methods need to be registered; without registration,
        //    Method.invoke() throws "Cannot reflectively invoke method" or NoSuchMethodException.
        hints.reflection().registerType(java.lang.reflect.Executable.class,
            MemberCategory.INVOKE_PUBLIC_METHODS);
        hints.reflection().registerType(java.lang.reflect.Parameter.class,
            MemberCategory.INVOKE_PUBLIC_METHODS);

        // 7. DTOs/entities/models + array types — SpringDoc WebFluxSupportConverter
        //    converts Flux<T> to T[] for OpenAPI schema, requiring T[] to be reflectable
        var appClasses = List.of(
            "br.webmobi.dadospessoais.dto.PessoaResponseDTO",
            "br.webmobi.dadospessoais.dto.ConhecimentoResponseDTO",
            "br.webmobi.dadospessoais.entity.Pessoa",
            "br.webmobi.dadospessoais.entity.Conhecimento",
            "br.webmobi.dadospessoais.model.PessoaModel",
            "br.webmobi.dadospessoais.model.ConhecimentoModel"
        );
        for (var className : appClasses) {
            hints.reflection().registerTypeIfPresent(cl, className,
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_PUBLIC_METHODS,
                MemberCategory.DECLARED_FIELDS);
            hints.reflection().registerTypeIfPresent(cl, className + "[]",
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS);
        }
    }
}
