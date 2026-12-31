# Code 212 Projets — du dépôt Git au Product Label

Projet de classe 02, ENSA Marrakech, ingénierie logicielle. Réalisation indépendante à partir du code Java 17 du projet 1 (réservations), conservé avec ses tests. Nouvelle fonctionnalité : suivi des soumissions. Aucun dépôt d'un autre groupe n'est utilisé. Les sources Java existantes du projet 1 restent utilisables ; le point d'entrée du nouveau JAR est ProjectsApplication.

## 1. Architecture

Équipe → POST /submissions (VERIFYING) → CI Maven / PostgreSQL / Pact → TO_FIX ou VERIFIED → publication OCI et provenance du job de confiance → approbation d'encadrant → DEPLOYING → recette digest + santé → READY ou DEPLOY_FAILED → Product Label uniquement READY.
Les transitions SQL sont atomiques, verrouillées par ligne. Les répétitions identiques de résultat sont idempotentes, un SHA différent et une seconde soumission (projet, SHA) sont refusés. L'API utilise des jetons distincts pour chaque rôle de mutation. Les lectures sont publiques dans le labo local. Le manifeste de provenance est un artefact de confiance Jenkins, pas une signature cryptographique ; les permissions du job et du registre doivent être restreintes.

## 2. Prérequis et démarrage

JDK 17, Maven 3.9+, Docker Desktop en mode conteneurs Linux, Docker Compose, Python 3, Git, crane (résolution de digest), Jenkins avec Pipeline, Git, JUnit, Credentials Binding. Le Jenkinsfile utilise un agent Linux (ou agent WSL/VM Linux équipé). Testcontainers démarre PostgreSQL 16.6 par défaut.
Le ZIP du modèle Projet 2 et son CSV n'ont pas été fournis ; le socle Projet 1 est réutilisé. Le petit CSV `examples/events-exemple-reconstitue.csv` est une reconstruction pédagogique seulement pour contrôler le calcul des 13 min précisé dans l'énoncé.

Sur un terminal Bash Linux/WSL :
```bash
cp .env.example .env
# Éditer .env et utiliser des secrets distincts (pas CHANGE_ME).
set -a; source .env; set +a
docker compose up -d postgres registry
mvn -B clean verify
java -jar target/code212-projets-1.0.0.jar 18090
# Depuis un autre terminal dont l'environnement est chargé :
curl -fsS http://localhost:18090/health
python3 scripts/tracker.py list
```
Sans Docker, les tests PostgreSQL peuvent être exécutés sur une instance éphémère dédiée :
`TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/postgres TEST_DB_USER=code212 mvn -B clean verify`. Les tests créent et détruisent chacun leur propre schéma. Ne pas utiliser une base de production. Les tests Pact sont réels : Surefire génère le contrat dans target/pacts ; Failsafe vérifie le fournisseur HTTP.

## 3. Jenkins et reproduction des trois versions

1. Cloner le dépôt (branches main et gitops, tags demo-*). Créer un job Pipeline from SCM, avec la branche voulue et Jenkinsfile. Jenkins peut utiliser une branche de validation dédiée sans faire échouer main.
2. Déployer le tracker (commande précédente). Déclarer TRACKER_URL accessible à l'agent, les outils Maven/Java/Python/crane, et le secret text Jenkins pour CI_TOKEN. Créer la soumission à partir du SHA complet :
```bash
python3 scripts/tracker.py submit --project code212 --commit "$(git rev-parse HEAD)"
```
3. Build with Parameters : SUBMISSION_ID = ID retourné, CI_CREDENTIAL_ID = secret text de CI ; PUBLISH_IMAGE = true pour les révisions à publier, IMAGE_REPO = localhost:5000/code212/projets (adapter l'adresse). IMAGE_MODE=docker. Ne pas utiliser Maven en mode hors ligne (-o), car CycloneDX ignore alors la génération du SBOM. Le job enregistre son vrai nom + numéro, publie JUnit même sur échec et refuse publication si Maven ou Pact échoue.
4. Consulter les tags `demo-v1`, `demo-migration-ok`, `demo-pact-rouge`, `demo-v2`, `demo-v3`. V1 a une migration volontairement invalide ; le tag migration-ok rétablit le SQL ; pact-rouge retire commit du fournisseur ; V2 restaure le champ ; V3 est la candidate. Ces tags sont des versions de démonstration, main contient le code réparé.
5. Télécharger target/provenance.json et target/bom.json du job validé. Vérifier le digest (crane) contre le manifeste du job de confiance avant approbation :
```bash
python3 scripts/image_proof.py verify --commit "$SHA" --build "$BUILD" --image "$IMAGE_REPO:$SHA" --sbom bom.json --file provenance.json
python3 scripts/tracker.py approve --id "$ID" --digest "$DIGEST"
python3 scripts/render_gitops.py --proof provenance.json --sbom bom.json --commit "$SHA" --build "$BUILD" --image "$IMAGE_REPO:$SHA"
```
Effectuer la modification dans la branche de configuration `gitops` seulement après vérification + approbation. Le fallback `IMAGE_MODE=crane` (crane append/mutate avec une base JRE préparée) crée réellement une image dans le registre, mais ne prétend pas exécuter Dockerfile. Le paramètre BASE_IMAGE doit alors désigner la base, préférablement épinglée par digest.

## 4. Recette / GitOps

Lancer la recette locale à partir du digest, pas du tag. Avec Docker, DB_URL doit être accessible depuis les conteneurs (sur Docker Desktop utiliser host.docker.internal, ou un réseau Docker commun ; déclarer les variables localement).
```bash
python3 scripts/recipe.py --proof provenance.json --image "$IMAGE_REPO@$DIGEST" --mode docker --out recipe.json
python3 scripts/tracker.py recipe --id "$ID" --digest "$DIGEST" --healthy true
python3 scripts/tracker.py label --id "$ID"
```
Pour V3, ajouter `--unhealthy`, constater le 503 et publier `--healthy false`. Ne pas appeler label sur une version DEPLOY_FAILED. Pour un exercice sans Docker, `--mode jvm` extrait le JAR depuis l'image effectivement lue dans le registre, vérifie son SHA-256, lance Java et mesure /health. Ce mode ne constitue pas une exécution en conteneur.

Argo CD : vérifier repoURL dans gitops/argo/application.yaml et utiliser la branche gitops. Créer le namespace/code212-runtime Secret avec les variables runtime, sans commiter ses valeurs, et donner accès au registre aux nœuds. Appliquer l'Application ; contrôler `argocd app get code212-recipe` et `kubectl get pods -n code212 -o jsonpath='{.items[*].status.containerStatuses[*].imageID}'`. Les manifestes sont épinglés à @sha256. Revert du commit de configuration candidat puis resynchronisation et /health. Ne pas déplacer un tag pour un rollback.
Les manifestes Rollouts sont une alternative au Deployment, non à appliquer simultanément à sa place sans adapter les Services. Installer Argo Rollouts, Prometheus, relabeler `rollouts-pod-template-hash` vers le label `rollouts_pod_template_hash`, ajuster l'adresse Prometheus. 5 replicas, 20% candidat par nombre de pods (part de trafic approximative), 60s avant analyse ; fenêtre Prometheus 1 min, 3 mesures toutes les 15s, >=20 requêtes par fenêtre, p95 <=150 ms. Générer un trafic suffisant vers le service, et observer `kubectl argo rollouts get rollout code212-canary -w`. L'application expose /metrics.
Sans cluster, `scripts/canary.py --stable <ref@digest> --candidate <ref@digest> --stable-proof <json> --candidate-proof <json> --mode docker --out proof-local/canary` compare deux conteneurs sous charge identique, puis 20% de trafic simulé. Mode JVM disponible si Docker indisponible ; résultat étiqueté simulation.

## 5. Mesures

```bash
python3 scripts/metrics.py examples/events-exemple-reconstitue.csv --start 2026-01-01T00:00:00Z --end 2026-01-02T00:00:00Z
python3 scripts/export_events.py --out proof-local/events
python3 scripts/tracker.py events
```
CSV attendu : revision,build,digest,status,commit_at,ready_at. Le script export_events.py produit ce CSV à partir du tracker et de Git ; compare_pipeline.py calcule les moyennes à partir du fichier jenkins-runs.json. La mesure prend READY uniquement, durée commit-recette en minutes, fréquence = livraisons / durée de période (jours). Pour la comparaison des pipelines, même SHA, même agent, quatre runs alternés avec BASELINE_REPEAT_TESTS (true/false), sans nouvelle publication, cache Maven préchauffé. Les preuves de la validation indépendante sont dans le dossier preuves joint à l'archive, avec résultats effectivement constatés et limites.

## 6. Dépôt Git

Le dépôt contient la branche `main` (code), la branche `gitops` (configuration déployée) et les tags `demo-*` et `recipe-*` des scénarios.
Les pipelines de validation utilisent une branche dédiée pour rejouer les tags, sans faire échouer `main`.

## 7. Tests et codes de retour de l'API

`mvn -B clean verify` exécute les tests métier, PostgreSQL, HTTP et Pact. Les scripts Python se testent avec :
```bash
python3 -m unittest discover -s scripts -p 'test_*.py'
```
| Code | Signification |
|---|---|
| 400 | entrée invalide (JSON, SHA, digest, identifiant) |
| 403 | jeton absent ou rôle non autorisé |
| 404 / 405 | route ou soumission inconnue / méthode refusée |
| 409 | règle métier : doublon, transition interdite, digest non attesté |
| 503 | PostgreSQL indisponible |

Testcontainers 1.21.4 est nécessaire avec Docker Engine 29 et suivants, qui refuse l'ancienne version d'API utilisée par 1.20.4. Pour rejouer les anciens tags `demo-*` sur ces versions, définir `JAVA_TOOL_OPTIONS=-Dapi.version=1.44`.
