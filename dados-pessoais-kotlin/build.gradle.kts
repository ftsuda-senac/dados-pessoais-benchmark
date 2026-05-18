plugins {
	kotlin("jvm") version "2.2.21"
	kotlin("plugin.spring") version "2.2.21"
	id("org.springframework.boot") version "4.0.6"
	id("io.spring.dependency-management") version "1.1.7"
	kotlin("plugin.jpa") version "2.2.21"
	id("org.graalvm.buildtools.native") version "0.10.4"
}

group = "br.webmobi"
version = "0.0.1-SNAPSHOT"

// Banco de dados selecionável via propriedade de projeto.
// Padrão (postgres): ./gradlew bootRun
// H2 sem Docker:     ./gradlew bootRun -Pdb=h2
val db = findProperty("db")?.toString() ?: "postgres"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(25)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-actuator")
	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-security")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webflux")
	implementation("io.projectreactor.kotlin:reactor-kotlin-extensions")
	implementation("org.jetbrains.kotlin:kotlin-reflect")
	implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")
	implementation("org.springdoc:springdoc-openapi-starter-webflux-ui:3.0.2")
	implementation("tools.jackson.module:jackson-module-kotlin")
	compileOnly("org.projectlombok:lombok")
	developmentOnly("org.springframework.boot:spring-boot-devtools")
	implementation("org.springframework.boot:spring-boot-starter-data-r2dbc")
	if (db == "h2") {
		implementation("org.springframework.boot:spring-boot-h2console")
		runtimeOnly("com.h2database:h2")
		runtimeOnly("io.r2dbc:r2dbc-h2")
	} else {
		runtimeOnly("org.postgresql:postgresql")
		runtimeOnly("org.postgresql:r2dbc-postgresql")
	}
	// spring-webmvc não é usado em runtime, mas precisa estar no classpath durante a compilação
	// nativa para que o GraalVM CE 25 não crashe com SIGSEGV ao tentar processar
	// WebMvcSecurityConfiguration (Spring Security registra essa classe para reflection mesmo
	// em apps WebFlux; ela implementa WebMvcConfigurer, que só existe em spring-webmvc).
	runtimeOnly("org.springframework:spring-webmvc")
	annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")
	annotationProcessor("org.projectlombok:lombok")
	testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
	testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
	testImplementation("org.springframework.boot:spring-boot-starter-security-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webflux-test")
	testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
	testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test")
	testImplementation("io.mockk:mockk:1.14.2")
	testCompileOnly("org.projectlombok:lombok")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
	testAnnotationProcessor("org.projectlombok:lombok")
}

kotlin {
	compilerOptions {
		jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_24
		freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=param-property", "-java-parameters")
	}
}

tasks.withType<JavaCompile>().configureEach {
	options.release = 24
	options.compilerArgs.add("-parameters")
}

graalvmNative {
	binaries {
		named("main") {
			// Nome explícito do binário gerado em build/native/nativeCompile/
			imageName.set("dados-pessoais")
			buildArgs.addAll(
				// Falha explicitamente se native-image não conseguir compilar;
				// sem isso, o GraalVM silenciosamente gera um stub que cai para JVM.
				"--no-fallback",
				// Imprime stack traces durante a compilação nativa para facilitar diagnóstico.
				"-H:+ReportExceptionStackTraces",
				// Faz o JBoss Logging delegar loggers básicos (Logger.getLogger) ao SLF4J,
				// alinhando com o backend Logback já usado pelo Spring Boot.
				// Os loggers @MessageLogger (Class.forName) são cobertos pelo NativeHints.
				"-Dorg.jboss.logging.provider=slf4j"
			)
		}
	}
	// Não tenta detectar GraalVM instalado localmente; o build nativo é feito via Docker.
	toolchainDetection.set(false)
}

allOpen {
	annotation("jakarta.persistence.Entity")
	annotation("jakarta.persistence.MappedSuperclass")
	annotation("jakarta.persistence.Embeddable")
}

tasks.withType<Test> {
	useJUnitPlatform()
}

// Repassa o perfil Spring à JVM fork do processAot para que o AOT inclua/exclua
// beans corretamente (ex: r2dbc exclui JPA). Sem isso, -Dspring.profiles.active
// definido no processo Gradle não é herdado pela JVM filho do AOT.
// Uso: ./gradlew nativeCompile -Dspring.profiles.active=r2dbc
tasks.withType<org.springframework.boot.gradle.tasks.aot.ProcessAot>().configureEach {
	val activeProfiles = System.getProperty("spring.profiles.active")
	if (!activeProfiles.isNullOrBlank()) {
		systemProperty("spring.profiles.active", activeProfiles)
	}
}
