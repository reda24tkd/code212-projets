apiVersion: apps/v1
kind: Deployment
metadata:
  name: code212-projets
  labels:
    app: code212-projets
  annotations:
    code212/commit: "@COMMIT@"
    code212/build: "@BUILD@"
spec:
  replicas: 1
  selector:
    matchLabels:
      app: code212-projets
  template:
    metadata:
      labels:
        app: code212-projets
      annotations:
        prometheus.io/scrape: "true"
        prometheus.io/path: "/metrics"
        prometheus.io/port: "8080"
    spec:
      containers:
        - name: app
          image: "@IMAGE@"
          ports:
            - containerPort: 8080
          envFrom:
            - secretRef:
                name: code212-runtime
          env:
            - name: BIND_ADDRESS
              value: "0.0.0.0"
            - name: DEMO_DELAY_MS
              value: "@DELAY@"
            - name: DEMO_UNHEALTHY
              value: "@UNHEALTHY@"
          readinessProbe:
            httpGet:
              path: /health
              port: 8080
            periodSeconds: 3
            timeoutSeconds: 2
          livenessProbe:
            httpGet:
              path: /health
              port: 8080
            initialDelaySeconds: 15
            periodSeconds: 10
          securityContext:
            runAsNonRoot: true
            runAsUser: 10001
            allowPrivilegeEscalation: false
---
apiVersion: v1
kind: Service
metadata:
  name: code212-projets
spec:
  selector:
    app: code212-projets
  ports:
    - port: 8080
      targetPort: 8080
