dependencies {
  api(platform(project(":schema-platform-dependencies")))
  api(project(":schema-installer"))
  api(project(":schema-migrations"))
  api(project(":schema-model"))
  api(project(":schema-parser"))
  api(project(":schema-sql-generator"))

  implementation("org.liquibase:liquibase-core")

  testImplementation(project(":test-platform-dependencies"))
  testImplementation("org.testcontainers:testcontainers-junit-jupiter")
  testImplementation("org.testcontainers:testcontainers-postgresql")

  testRuntimeOnly("com.h2database:h2")
  testRuntimeOnly("org.postgresql:postgresql")
}
