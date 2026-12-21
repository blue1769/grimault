plugins {
	kotlin("jvm") version "2.3.21"
	kotlin("plugin.spring") version "2.3.21"
	id("org.springframework.boot") version "4.1.3"
	id("io.spring.dependency-management") version "1.1.7"
	kotlin("plugin.jpa") version "2.3.21"
}

group = "com.blustar"
version = "0.0.1-SNAPSHOT"

extra["hibernate.version"] = "7.4.18.Final"
extra["jackson-2-bom.version"] = "2.23.1"
extra["jackson-bom.version"] = "3.1.10"
extra["logback.version"] = "1.6.8"
extra["tomcat.version"] = "11.0.29"
extra["postgresql.version"] = "42.7.15"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(17)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.1.1")
	implementation("org.jetbrains.kotlin:kotlin-reflect")
	implementation("tools.jackson.module:jackson-module-kotlin")
	implementation("org.openapitools:jackson-databind-nullable:0.2.13")
	runtimeOnly("org.postgresql:postgresql")
	testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
	testImplementation("io.mockk:mockk:1.14.12")
	testImplementation("org.json:json:20260814")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")

	constraints {
		testImplementation("org.ow2.asm:asm:9.11.1")
		testImplementation("org.objenesis:objenesis:3.6") {
			because("CVE-2026-116486")
		}
	}
}

configurations.testImplementation {
	exclude(
		group = "com.vaadin.external.google",
		module = "android-json"
	)
}

kotlin {
	compilerOptions {
		freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=param-property")
	}
}

allOpen {
	annotation("jakarta.persistence.Entity")
	annotation("jakarta.persistence.MappedSuperclass")
	annotation("jakarta.persistence.Embeddable")
}

tasks.withType<Test> {
	useJUnitPlatform()
}

tasks.jar {
	enabled = false
}
