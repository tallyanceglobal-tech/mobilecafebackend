pipeline {
    agent any

    options {
        disableConcurrentBuilds()
        timeout(time: 30, unit: 'MINUTES')
    }

    stages {
        stage('Build & deploy') {
            steps {
                sh 'docker compose -f docker-compose.prod.yml up -d --build'
            }
        }

        stage('Health check') {
            steps {
                sh '''
                    for i in $(seq 1 30); do
                        if curl -fs http://azmn-backend:2585/api/issues/testimonials > /dev/null; then
                            echo "Backend is up"
                            exit 0
                        fi
                        sleep 5
                    done
                    echo "Backend did not respond"
                    docker logs --tail 80 azmn-backend
                    exit 1
                '''
            }
        }
    }

    post {
        always {
            sh 'docker image prune -f'
        }
    }
}
