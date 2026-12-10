/*
 * erp-common CI 파이프라인
 * - 모든 브랜치(main, dev), PR, 태그: 빌드 + 테스트
 * - v* 태그(예: v0.1.0): 버전 검증 후 GitHub Packages 배포
 * 체크아웃은 Organization Folder가 자동으로 하므로 별도 단계 불필요.
 */
pipeline {
    // 별도 에이전트 없이 Jenkins 서버(Built-In Node)의 실행기에서 빌드
    agent any

    options {
        // 테스트가 멈춰도 실행기를 무한정 점유하지 않도록 제한
        timeout(time: 30, unit: 'MINUTES')
        // jenkins_home 디스크 보호: 빌드 기록은 최근 20개만 보관
        buildDiscarder(logRotator(numToKeepStr: '20'))
        // 같은 브랜치/PR에 새 커밋이 오면 진행 중인 이전 빌드는 취소
        disableConcurrentBuilds(abortPrevious: true)
        // 콘솔 로그 각 줄에 시간 표시
        timestamps()
    }

    stages {
        stage('Build & Test') {
            steps {
                // build = 컴파일 + 테스트(Testcontainers 포함) + jar
                // --no-daemon: 빌드 후 Gradle 프로세스를 종료해 메모리를 반환
                sh './gradlew clean build --no-daemon'
            }
            post {
                always {
                    // 성공/실패와 관계없이 테스트 결과를 Jenkins 화면에 수집
                    // 테스트가 없는 모듈이 있어도 실패로 처리하지 않음
                    junit allowEmptyResults: true, testResults: '**/build/test-results/test/*.xml'
                }
            }
        }

        stage('Verify Version') {
            // v로 시작하는 태그 빌드에서만 실행 (TAG_NAME 예: v0.1.0)
            when { tag 'v*' }
            steps {
                sh '''
                    # gradle.properties의 version 값과 태그가 일치하는지 확인
                    # 같은 버전은 재배포가 불가능하므로 잘못된 배포를 사전에 차단
                    PROJECT_VERSION=$(grep '^version=' gradle.properties | cut -d= -f2)
                    if [ "v${PROJECT_VERSION}" != "${TAG_NAME}" ]; then
                        echo "태그(${TAG_NAME})와 gradle.properties의 version(${PROJECT_VERSION})이 다릅니다."
                        exit 1
                    fi
                '''
            }
        }

        stage('Publish') {
            when { tag 'v*' }
            steps {
                // Jenkins 자격증명 github-packages(classic PAT, write:packages)를
                // 이 블록 안에서만 GPR_USER/GPR_TOKEN 환경변수로 노출
                withCredentials([usernamePassword(credentialsId: 'github-packages',
                                                  usernameVariable: 'GPR_USER',
                                                  passwordVariable: 'GPR_TOKEN')]) {
                    // 작은따옴표: Groovy 문자열 치환을 막아 토큰이 명령 문자열에 박히지 않게 함
                    sh './gradlew publish --no-daemon'
                }
            }
        }
    }
}
