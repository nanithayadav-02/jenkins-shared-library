def call(Map config = [:], Closure deployApp) {
    pipeline {
        environment {
            tag = sh(returnStdout: true, script: "git rev-parse --short=10 HEAD").trim()
            REPO_NAME = "${config.repo}"
            AWS_ACCOUNT_ID = "${config.awsAccount}"
            AWS_DEFAULT_REGION = "${config.awsRegion}"
            SHD_DEPLOY = "${config.deploy}"
            WORKSPACE = "${WORKSPACE}"
            WORKSPACE2 = "$WORKSPACE"

            IMAGE_REPO_NAME = "levernfulcrum/${REPO_NAME}"
            REPOSITORY_URL = "https://${AWS_ACCOUNT_ID}.dkr.ecr.${AWS_DEFAULT_REGION}.amazonaws.com"
        }
        agent any
        triggers {
            pollSCM "* * * * *"
        }
        tools {
            nodejs "nodejs17"
        }
        stages {
            stage('Install Dependencies') {
                steps {
                    echo '=== Installing LnF Application Dependencies ==='
                    sh 'npm install'
                }
            }

            stage('Build Application') {
                steps {
                    echo '=== Building LnF Application ==='
                    echo "SHD_DEPLOY? = ${SHD_DEPLOY}"
                    echo "${WORKSPACE}"
                    echo "$WORKSPACE"
                    echo "env.WORKSPACE"
                    echo "${env.WORKSPACE}"
                    sh 'npm run build'
                }
            }
            stage('Package Application') {
                steps {
                    echo '=== Building LnF Docker Image ==='
                    script {
                        docker.withTool('docker-latest') {
                            docker.build("${IMAGE_REPO_NAME}:${BUILD_NUMBER}-${tag}", ".")
                            docker.build("${IMAGE_REPO_NAME}:latest", ".")
                        }

                    }
                }
            }
            stage('Push Container Image') {
                steps {
                    echo '=== Pushing Container Image to DockerHub ==='
                    script {
                        docker.withTool('docker-latest') {
                            withCredentials([usernamePassword(credentialsId: 'dockerhub',
                                    usernameVariable: 'USERNAME', passwordVariable: 'PASSWORD')]) {
                                sh "docker login -u ${USERNAME} -p ${PASSWORD} https://index.docker.io/v1/"
                                sh "docker push ${IMAGE_REPO_NAME}:${BUILD_NUMBER}-${tag}"
                                sh "docker push ${IMAGE_REPO_NAME}:latest"
                            }
                        }

                        echo '=== Pushing Container Image to ECR ==='
                        sh "aws ecr get-login-password --region ${AWS_DEFAULT_REGION} | docker login --username AWS --password-stdin ${AWS_ACCOUNT_ID}.dkr.ecr.${AWS_DEFAULT_REGION}.amazonaws.com"
                        sh "docker tag ${IMAGE_REPO_NAME} ${AWS_ACCOUNT_ID}.dkr.ecr.${AWS_DEFAULT_REGION}.amazonaws.com/${IMAGE_REPO_NAME}:${BUILD_NUMBER}-${tag}"
                        sh "docker tag ${IMAGE_REPO_NAME} ${AWS_ACCOUNT_ID}.dkr.ecr.${AWS_DEFAULT_REGION}.amazonaws.com/${IMAGE_REPO_NAME}:latest"
                        sh "docker push ${AWS_ACCOUNT_ID}.dkr.ecr.${AWS_DEFAULT_REGION}.amazonaws.com/${IMAGE_REPO_NAME}:${BUILD_NUMBER}-${tag}"

                    }
                }
            }
            stage('Deploy Application') {
                steps {
                    script {
                        if("${env.SHD_DEPLOY}" == 'true') {
                            deployApp().call()
                        }
                    }
                }
            }
            stage('Cleanup') {
                steps {
                    echo '=== Remove local images ==='
                    script {
                        echo '=== Delete the local docker images ==='
                        docker.withTool('docker-latest') {
//                            sh("docker rmi -f ${IMAGE_REPO_NAME}:${BUILD_NUMBER}-${tag} || true")
//                            sh("docker rmi -f ${IMAGE_REPO_NAME}:latest || true")
                            sh("docker rmi -f ${AWS_ACCOUNT_ID}.dkr.ecr.${AWS_DEFAULT_REGION}.amazonaws.com/${IMAGE_REPO_NAME}:${BUILD_NUMBER}-${tag} || true")
                            sh("docker rmi -f ${AWS_ACCOUNT_ID}.dkr.ecr.${AWS_DEFAULT_REGION}.amazonaws.com/${IMAGE_REPO_NAME}:latest || true")
                            sh("docker images")
                        }

                    }
                }
            }
        }
    }
}