def call(Map config = [:], Closure deployApp) {
    pipeline {
        environment {
            tag = sh(returnStdout: true, script: "git rev-parse --short=10 HEAD").trim()
            REPO_NAME = "${config.repo}"
            AWS_ACCOUNT_ID = "${config.awsAccount}"
            AWS_DEFAULT_REGION = "${config.awsRegion}"
            SHD_DEPLOY = "${config.deploy}"

            IMAGE_REPO_NAME = "levernfulcrum/${REPO_NAME}"
            REPOSITORY_URL = "https://${AWS_ACCOUNT_ID}.dkr.ecr.${AWS_DEFAULT_REGION}.amazonaws.com"
        }

        agent any

        triggers {
            pollSCM "* * * * *"
        }

        tools {
            maven 'default_mvn'
            jdk 'openjdk11'
        }

        stages {

            stage('Build Application') {
                steps {
                    echo '=== Building LnF Application ==='
                    echo "tag = ${tag}"
                    echo "SHD_DEPLOY? = ${SHD_DEPLOY}"
                    sh 'mvn -B -DskipTests clean package'
                }
            }

            stage('Test Application') {
                steps {
                    echo '=== Testing LnF Application ==='
                    sh 'mvn test'
                }
                post {
                    always {
                        junit 'target/surefire-reports/*.xml'
                    }
                }
            }
            stage('Upload artefacts') {
                steps {
                    script {
                        def server = Artifactory.server 'lnf-arti'
                        def buildInfo = Artifactory.newBuildInfo()
                        buildInfo.env.capture = true
                        def rtMaven = Artifactory.newMavenBuild()
                        rtMaven.tool = 'default_mvn' // Tool name from Jenkins configuration
                        rtMaven.opts = "-Denv=dev"
                        rtMaven.deployer releaseRepo:'libs-release-local', snapshotRepo:'libs-snapshot-local', server: server
                        rtMaven.resolver releaseRepo:'libs-release', snapshotRepo:'libs-snapshot', server: server

                        rtMaven.run pom: 'pom.xml', goals: 'clean install', buildInfo: buildInfo

                        buildInfo.retention maxBuilds: 10, maxDays: 7, deleteBuildArtifacts: true
                        // Publish build info.
                        server.publishBuildInfo buildInfo

                        def uploadSpec = """{
                            "files": [{
                               "pattern": "target/*.jar",
                               "target": "maven-libs-snapshot-local/com/technofacts/lnf/${REPO_NAME}/1.0.0-SNAPSHOT/"
                            }]
                            }"""
                        server.upload(uploadSpec)
                    }
                }
            }
            stage ('Test') {
                rtMaven.run pom: "${WORKSPACE}/${REPO_NAME}/pom.xml", goals: 'clean test'
            }

            stage ('Install') {
                rtMaven.run pom: "${WORKSPACE}/${REPO_NAME}/pom.xml", goals: 'install', buildInfo: buildInfo
            }

            stage ('Deploy') {
                rtMaven.deployer.deployArtifacts buildInfo
            }
            stage ('Publish build info') {
                server.publishBuildInfo buildInfo
            }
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
            stage('Deploy Application') {
                steps {
                    script {
                        if("${env.SHD_DEPLOY}" == 'true') {
                            deployApp().call()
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