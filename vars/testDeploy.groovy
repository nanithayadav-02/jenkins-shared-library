#!groovy

def call(Map config = [:], Closure makeStage) {
    pipeline {

        agent any

        triggers {
            pollSCM "* * * * *"
        }

        stages {
            stage('S1S1') {
                steps {
                    echo '=== S1 S1 ==='
                }
            }
            stage('S1S2') {
                steps {
                    script {
                        makeStage().call()
                    }
                }
            }
        }
    }
}
def makeStage = {
    return {
        stage('a') {
            echo 'Hello World'
        }
    }
}