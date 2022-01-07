def call(Map config = [:]) {
    pipeline {
        environment {
            tag = sh(returnStdout: true, script: "git rev-parse --short=10 HEAD").trim()
            REPO_NAME = "${config.repo}"
            AWS_ACCOUNT_ID = "${config.awsAccount}"
            AWS_DEFAULT_REGION = "${config.awsRegion}"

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
            stage('Checkout SCM'){
                steps {
                    checkout(
                        [
                            $class: 'GitSCM',
                            branches: [
                                    [
                                            name: '*/master'
                                    ]
                            ],
                            doGenerateSubmoduleConfigurations: false,
                            extensions: [
                                    [
                                            $class: 'SubmoduleOption',
                                            disableSubmodules: false,
                                            parentCredentials: true,
                                            recursiveSubmodules: true,
                                            reference: '',
                                            trackingSubmodules: false
                                    ]
                            ],
                            submoduleCfg: [],
                            userRemoteConfigs: [
                                    [
                                            credentialsId: 'jenkins-bitbucket-cedar',
                                            url: 'https://cedar-codes@bitbucket.org/technofacts/lnf-hrm.git'
                                    ]
                            ]
                        ]
                    )
                }

            }


            stage('Install Dependencies') {
                steps {
                    echo '=== Installing LnF Application Dependencies ==='
                    sh 'git submodule update --init --recursive'
                    sh 'npm install'
                }
            }

            stage('Build Application') {
                steps {
                    echo '=== Building LnF Application ==='
                    sh 'npm run build'
                }
            }
//         stage('Test Application') {
//             steps {
//                 echo '=== Testing LnF Application ==='
//                 sh 'npm run test:unit'
//                 sh 'npm run test:e2e'
//             }
//         }
            stage('Package Application') {
                steps {
                    echo '=== Building LnF Docker Image ==='
                    script {
                        docker.withTool('docker-latest') {
                            def image1 = docker.build("${IMAGE_REPO_NAME}:${BUILD_NUMBER}-${tag}", ".")
                            def image2 = docker.build("${IMAGE_REPO_NAME}:latest", ".")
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
