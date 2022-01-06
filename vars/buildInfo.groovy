def call(){
    def tokenMap = [:]

    def buildPropertiesFile = "${WORKSPACE}/build.properties"
    if(fileExists(file: buildPropertiesFile)){
        def props = readProperties(file: buildPropertiesFile)
        tokenMap['artifactVersion'] = props.'artifactVersion'
        env.ARTIFACT_NAME = props.'artifactName'
    }
    println tokenMap
    tokenMap
}