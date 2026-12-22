dependencies {
  api(platform(project(":schema-platform-dependencies")))
  api(project(":schema-diff"))
  implementation(project(":schema-model"))
  implementation(project(":schema-sql-generator"))
  implementation("org.slf4j:slf4j-api")

  testImplementation(project(":test-platform-dependencies"))
  testImplementation(project(":schema-parser"))

  testImplementation("org.testcontainers:testcontainers-junit-jupiter")
  testImplementation("org.testcontainers:testcontainers-mssqlserver")
  testImplementation("org.testcontainers:testcontainers-postgresql")

  testRuntimeOnly("com.h2database:h2")
  testRuntimeOnly("com.microsoft.sqlserver:mssql-jdbc")
  testRuntimeOnly("org.postgresql:postgresql")
}
