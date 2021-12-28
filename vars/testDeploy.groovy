def call(Map config = [:], Closure body) {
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
            stage('S1S1') {
                steps {
                    body()
                }
            }
        }
    }
}