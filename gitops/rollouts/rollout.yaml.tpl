apiVersion: argoproj.io/v1alpha1
kind: Rollout
metadata:
  name: code212-canary
spec:
  replicas: 5
  selector:
    matchLabels:
      app: code212-canary
  strategy:
    canary:
      steps:
        - setWeight: 20
        - pause: {duration: 60s}
        - analysis:
            templates:
              - templateName: health-latency
            args:
              - name: pod-hash
                valueFrom:
                  podTemplateHashValue: Latest
        - setWeight: 100
  template:
    metadata:
      labels:
        app: code212-canary
      annotations:
        prometheus.io/scrape: "true"
        prometheus.io/path: "/metrics"
        prometheus.io/port: "8080"
    spec:
      containers:
        - name: app
          image: "@IMAGE@"
          envFrom:
            - secretRef:
                name: code212-runtime
          env:
            - name: BIND_ADDRESS
              value: "0.0.0.0"
            - name: DEMO_DELAY_MS
              value: "@DELAY@"
          ports: [{containerPort: 8080}]
          readinessProbe:
            httpGet: {path: /health, port: 8080}
---
apiVersion: v1
kind: Service
metadata:
  name: code212-canary
spec:
  selector: {app: code212-canary}
  ports: [{port: 8080, targetPort: 8080}]
