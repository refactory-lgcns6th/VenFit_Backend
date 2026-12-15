// 배포 계획서(2026-12-15) "Jenkins 파이프라인" 단계를 따른다.
// 검사·빌드 파드에는 AWS 권한이 없다. ECR 푸시 단계만 IRSA 서비스 계정(ecr-push) 파드에서 돈다.
// 도구 이미지는 다이제스트로 고정한다(2026-03 aquasec/trivy 태그 변조 사고와 같은 유형 대비).

def BUILD_POD = '''
apiVersion: v1
kind: Pod
spec:
  automountServiceAccountToken: false
  containers:
  - name: jdk
    image: eclipse-temurin:25-jdk@sha256:a3004be8af9de358fb952d3535a3c3475d16d32430b9dff29f91a6fb8f9c8677
    command: [cat]
    tty: true
  - name: semgrep
    image: semgrep/semgrep:1.189.0@sha256:2408c330d17e5454690bb878ecbe48161ca20dca131c763128f0dc4b01e27d40
    command: [cat]
    tty: true
  - name: trivy
    image: aquasec/trivy:0.77.0@sha256:6c905f47039ccead7e05e9c452b9a880e02d5a410d7eb6b70fa71fd9f7f54a36
    command: [cat]
    tty: true
  - name: buildkit
    image: moby/buildkit:v0.35.2-rootless@sha256:0d706fe3ed5604c894881c3c2b15a15f786f90520c3e40d3954b93c03db52585
    command: [cat]
    tty: true
    env:
    - name: BUILDKITD_FLAGS
      value: --oci-worker-no-process-sandbox
    securityContext:
      runAsUser: 1000
      runAsGroup: 1000
      seccompProfile: {type: Unconfined}
      appArmorProfile: {type: Unconfined}
'''

def PUSH_POD = '''
apiVersion: v1
kind: Pod
spec:
  serviceAccountName: ecr-push
  containers:
  - name: aws
    image: amazon/aws-cli:2.44.0@sha256:1afa1f6e3d188721ec4fb03bea56f7974e621f0e29adccffa0533fcd01f198ce
    command: [cat]
    tty: true
  - name: crane
    image: gcr.io/go-containerregistry/crane:debug@sha256:e78770b31258a3846f878036d9c1f63fbe4c871f9f56990bf77fd95c013e3c1b
    command: [/busybox/cat]
    tty: true
'''

pipeline {
  agent { kubernetes { yaml BUILD_POD } }

  // 입구가 내부 ALB라 GitHub 웹훅을 받을 수 없어 폴링한다
  triggers { pollSCM('H/5 * * * *') }

  environment {
    AWS_REGION    = 'ap-northeast-2'
    // ECR_REGISTRY(<계정ID>.dkr.ecr.ap-northeast-2.amazonaws.com)와 SBOM_BUCKET은 Jenkins 전역 환경 변수로 넣는다
    IMAGE         = "${env.ECR_REGISTRY}/venfit-customer-a/backend"
    DEPLOY_REPO   = 'github.com/refactory-lgcns6th/venfit-deploy.git'
    DEPLOY_VALUES = 'backend/values.yaml'
  }

  stages {
    stage('테스트') {
      steps {
        container('jdk') { sh 'sh gradlew --no-daemon build' }
      }
      post { always { junit 'build/test-results/test/*.xml' } }
    }

    // 2~5단계는 실패해도 다음 검사를 계속 돌리고, 차단 여부는 게이트에서 한 번에 정한다
    stage('정적 분석 (Semgrep)') {
      steps {
        container('semgrep') {
          catchError(buildResult: 'FAILURE', stageResult: 'FAILURE') {
            sh 'semgrep scan --config p/default --severity ERROR --error --metrics off'
          }
        }
      }
    }

    stage('비밀정보·IaC 검사 (Trivy)') {
      steps {
        container('trivy') {
          catchError(buildResult: 'FAILURE', stageResult: 'FAILURE') {
            sh 'trivy fs --scanners secret --exit-code 1 .'
          }
          catchError(buildResult: 'FAILURE', stageResult: 'FAILURE') {
            sh 'trivy config --severity HIGH,CRITICAL --exit-code 1 .'
          }
        }
      }
    }

    stage('이미지 빌드') {
      steps {
        container('buildkit') {
          sh '''
            buildctl-daemonless.sh build --frontend dockerfile.v0 \
              --local context=. --local dockerfile=. \
              --output type=docker,name=venfit-backend:build,dest=image.tar
          '''
        }
      }
    }

    stage('취약점 검사·SBOM') {
      steps {
        container('trivy') {
          sh 'trivy image --input image.tar --format cyclonedx --output sbom.cdx.json'
          catchError(buildResult: 'FAILURE', stageResult: 'FAILURE') {
            sh 'trivy image --input image.tar --severity HIGH,CRITICAL --ignore-unfixed --exit-code 1'
          }
        }
        // shortcut: 이미지 tar를 Jenkins 컨트롤러 디스크를 거쳐 넘긴다. 이미지가 수백 MB를 넘으면 S3 임시 경로로 바꾼다
        stash name: 'image', includes: 'image.tar,sbom.cdx.json'
      }
    }

    stage('차단 게이트') {
      steps {
        script {
          if (currentBuild.currentResult != 'SUCCESS') {
            error('차단 게이트: 앞 단계 검사에서 막혔습니다. 단계별 로그를 확인하세요.')
          }
        }
      }
    }

    // 검사를 통과한 바로 그 tar를 올리고, 올라간 다이제스트를 배포 저장소에 적는다
    stage('ECR 푸시·다이제스트 기록') {
      when {
        branch 'main'
        beforeAgent true
      }
      agent { kubernetes { yaml PUSH_POD } }
      steps {
        unstash 'image'
        container('aws') {
          sh '''
            aws ecr get-login-password --region "$AWS_REGION" > .ecr-pass
            aws s3 cp sbom.cdx.json "s3://$SBOM_BUCKET/backend/$GIT_COMMIT-$BUILD_NUMBER.cdx.json"
          '''
        }
        container(name: 'crane', shell: '/busybox/sh') {
          sh '''
            crane auth login "$ECR_REGISTRY" -u AWS --password-stdin < .ecr-pass && rm .ecr-pass
            crane push image.tar "$IMAGE:$GIT_COMMIT-$BUILD_NUMBER" --image-refs image-ref.txt
          '''
        }
        script { env.IMAGE_DIGEST = readFile('image-ref.txt').trim().split('@')[1] }
        // shortcut: 다른 서비스 파이프라인과 동시에 push하면 거절된다. 잦아지면 pull --rebase 재시도를 넣는다
        withCredentials([usernamePassword(credentialsId: 'github-deploy', usernameVariable: 'GIT_USER', passwordVariable: 'GIT_TOKEN')]) {
          sh '''
            git clone --depth 1 "https://$GIT_USER:$GIT_TOKEN@$DEPLOY_REPO" deploy
            cd deploy
            sed -i "s|^\\( *digest:\\).*|\\1 $IMAGE_DIGEST|" "$DEPLOY_VALUES"
            git -c user.name=jenkins -c user.email=jenkins@venfit.local commit -am "backend: $IMAGE_DIGEST"
            git push origin HEAD
          '''
        }
      }
    }
  }

  post {
    always { archiveArtifacts artifacts: 'sbom.cdx.json', allowEmptyArchive: true }
    unsuccessful {
      slackSend color: 'danger', message: "벤핏 backend ${env.BRANCH_NAME} #${env.BUILD_NUMBER} 실패 또는 차단: ${env.BUILD_URL}"
    }
  }
}
