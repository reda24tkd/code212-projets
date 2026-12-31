pipeline {
    agent any
    options { skipDefaultCheckout(); disableConcurrentBuilds(); timestamps() }
    parameters {
        booleanParam(name: 'BASELINE_REPEAT_TESTS', defaultValue: false, description: 'Ancienne méthode : test, puis clean verify')
        string(name: 'SUBMISSION_ID', defaultValue: '', description: 'ID soumis, vide = CI seule')
        booleanParam(name: 'PUBLISH_IMAGE', defaultValue: false, description: 'Publier et attester après tous les contrôles')
        choice(name: 'IMAGE_MODE', choices: ['docker','crane'], description: 'Docker normal, crane alternative documentée')
        string(name: 'IMAGE_REPO', defaultValue: '', description: 'registre/repo')
        string(name: 'CI_CREDENTIAL_ID', defaultValue: '', description: 'Secret text du tracker, vide uniquement en labo local configuré')
    }
    stages {
        stage('Checkout exact') {
            steps {
                checkout scm
                script {
                    env.GIT_COMMIT = sh(script: 'git rev-parse HEAD', returnStdout: true).trim()
                    env.CI_BUILD = "${env.JOB_NAME}#${env.BUILD_NUMBER}"
                }
                sh 'git log -1 --format="%H %cI"; java -version; mvn -version'
            }
        }
        stage('Vérification Maven et Pact') {
            steps {
                script {
                    if (params.BASELINE_REPEAT_TESTS) { sh 'mvn -B -ntp test' }
                }
                sh 'mvn -B -ntp clean verify'
            }
            post {
                always {
                    junit testResults: 'target/surefire-reports/TEST-*.xml,target/failsafe-reports/TEST-*.xml', allowEmptyResults: true
                    archiveArtifacts artifacts: 'target/pacts/*.json,target/surefire-reports/*.xml,target/failsafe-reports/*.xml', allowEmptyArchive: true
                    script {
                        if (params.SUBMISSION_ID?.trim()) {
                            def result = currentBuild.currentResult == 'SUCCESS' ? 'true' : 'false'
                            def notify = { sh "python3 scripts/tracker.py build --id ${params.SUBMISSION_ID.toInteger()} --commit ${env.GIT_COMMIT} --build '${env.CI_BUILD}' --passed ${result}" }
                            if (params.CI_CREDENTIAL_ID?.trim()) {
                                withCredentials([string(credentialsId: params.CI_CREDENTIAL_ID, variable: 'CI_TOKEN')]) { notify() }
                            } else { notify() }
                        }
                    }
                }
            }
        }
        stage('Publication et provenance') {
            when { expression { params.PUBLISH_IMAGE } }
            steps {
                sh 'bash scripts/publish-image.sh'
                archiveArtifacts artifacts: 'target/code212-projets-1.0.0.jar,target/bom.json,target/provenance.json', fingerprint: true
                script {
                    if (params.SUBMISSION_ID?.trim()) {
                        def digest = sh(script: 'python3 -c \'import json;print(json.load(open("target/provenance.json"))["digest"])\'', returnStdout: true).trim()
                        def notify = { sh "python3 scripts/tracker.py attest --id ${params.SUBMISSION_ID.toInteger()} --commit ${env.GIT_COMMIT} --build '${env.CI_BUILD}' --digest ${digest}" }
                        if (params.CI_CREDENTIAL_ID?.trim()) {
                            withCredentials([string(credentialsId: params.CI_CREDENTIAL_ID, variable: 'CI_TOKEN')]) { notify() }
                        } else { notify() }
                    }
                }
            }
        }
        stage('Promotion autorisable') {
            when { expression { params.PUBLISH_IMAGE } }
            steps { echo 'Image attestée : demander une approbation séparée et vérifier le digest avant GitOps.' }
        }
    }
}
