// 배포 설정을 모듈마다 복사하지 않고 루트에서 한 번에 적용
subprojects {
    apply(plugin = "maven-publish")

    // java-library를 쓰는 모듈에만 적용(3개의 서브모듈 모두 적용)
    plugins.withType<JavaLibraryPlugin> {
        configure<JavaPluginExtension> {
            // 서비스 개발자가 IDE에서 공통 모듈 소스를 바로 볼 수 있게 소스 jar 산출물도 함께 배포
            withSourcesJar()
        }

        configure<PublishingExtension> {
            publications {
                create<MavenPublication>("maven") {
                    // java 컴포넌트: 메인 jar + (security의 경우) test-fixtures jar까지 포함
                    from(components["java"])
                    // 의존성 버전을 BOM으로 받고 있어서, 배포되는 pom에는
                    // 실제로 해석된 버전을 적어 Gradle이 아닌 소비자도 버전을 알 수 있도록 명시
                    versionMapping {
                        usage("java-api") { fromResolutionResult() }
                        usage("java-runtime") { fromResolutionResult() }
                    }
                }
            }
            repositories {
                maven {
                    name = "GitHubPackages"
                    url = uri("https://maven.pkg.github.com/team-preber/erp-common")
                    // Jenkins가 주입하는 환경변수. 토큰을 코드나 파일에 두지 않는다.
                    credentials {
                        username = System.getenv("GPR_USER")
                        password = System.getenv("GPR_TOKEN")
                    }
                }
            }
        }
    }
}
