# PayU Preprod Deployment Runbook

`payu-preprod` adalah production mirror dan final resilience gate. Baca [shared MOP](INFRASTRUCTURE_DEPLOYMENT.md) dan [DevSecOps architecture](../architecture/DEVSECOPS_ARCHITECTURE.md).

## Environment contract

| Item | Kontrak saat ini |
|:---|:---|
| Namespace | `payu-preprod` |
| Workload | `infrastructure/workloads/overlays/payu-preprod` |
| Data | `infrastructure/platform/data/overlays/preprod` |
| Messaging | `infrastructure/platform/messaging/overlays/preprod` |
| Argo Applications | `data-preprod`, `messaging-preprod`, `identity-preprod`, `payu-preprod` |
| Gate | Argo sync-wait → Cerberus health → Kraken chaos → CAB go/no-go |
| Approval | Security/pen-test + CAB; production-like capacity and policy |

Preprod harus mirror production security semantics. Profil single-zone/Ceph
cluster pada lab hanya membuktikan manifest dapat dirender dan dijalankan;
tidak membuktikan node failure, multi-AZ storage, atau regional DR.

## As-built 1.18.0 (2026-08-23)

> **Status live sandbox147 (2026-12-18 bootstrap)**: "Stack live: ... 31 workload Running" dan promotion lama di paragraf bawah adalah snapshot cluster 2026-08-23, BUKAN status live. Live sandbox147 (OCP 4.22.25): **`payu-preprod` 33/33 deployment Ready**, CNPG `payu-database` 3/3 healthy, Keycloak 2 instance, route/gateway/SSO memakai `*.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com`; `oc get applications,applicationsets -n openshift-gitops` tetap kosong; `payu` (prod) belum berisi workload. Kraken/Cerberus belum ter-deploy; skenario cluster-level tetap deferred (gap di `docs/roadmap/GATEWAY_ARCH.md`).

Profil lab sama dengan [SIT](INFRASTRUCTURE_DEPLOYMENT_SIT.md) §As-built (secret
plain, Infinispan standalone, Kafka :9092 plaintext, SSO bersama). Stack live:
CNPG + Kafka + Artemis + Keycloak + 31 workload Running. Kraken/Cerberus belum
ter-deploy → gate `kraken-chaos-gate` skip eksplisit (cek deployment sebelum
apply; fail-closed tetap berlaku setelah infra live — CHAOS-ENV-001).
Promotion terbukti: `account-service-promote-preprod-p9fcg` hijau.

## Preflight

```bash
rtk oc get applications.argoproj.io data-preprod messaging-preprod identity-preprod payu-preprod -n openshift-gitops
rtk oc get secret payu-database-app payu-database-superuser -n payu-preprod
rtk oc get cluster.postgresql.cnpg.io payu-database -n payu-preprod
rtk oc get kafka payu-kafka -n payu-preprod
rtk oc get sts payu-cache -n payu-preprod
rtk oc get deployments,pods -n payu-preprod
rtk oc apply --server-side --dry-run=server --field-manager=argocd-controller --force-conflicts -k infrastructure/platform/data/overlays/preprod
rtk oc apply --server-side --dry-run=server --field-manager=argocd-controller --force-conflicts -k infrastructure/platform/messaging/overlays/preprod
rtk oc apply --server-side --dry-run=server --field-manager=argocd-controller --force-conflicts -k infrastructure/workloads/overlays/payu-preprod
rtk oc kustomize infrastructure/platform/chaos/overlays/payu-preprod >/tmp/payu-preprod-kraken.yaml
```

> **Catatan live sandbox147 (2026-12-18)**: `oc get applications.argoproj.io ... -n openshift-gitops` mengembalikan kosong (bootstrap via direct overlay apply); Argo sync-wait tetap gate target setelah app-of-apps bootstrap. Overlay chaos kanonik adalah `infrastructure/platform/chaos/overlays/payu-preprod` (bukan path legacy `platform/security/chaos/kraken`).

Do not run an ad-hoc chaos pod. Pipeline task `kraken-chaos-gate` applies the
versioned overlay, waits for `deployment/cerberus` Available, then waits for
`job/kraken-run` Complete. Gate failure or timeout is fail-closed.
Before `oc apply`, the task allows only `NAMESPACE=payu-preprod`, renders with
`oc kustomize`, requires the scenario to pin `namespace_pattern: ^payu-preprod$`
and an explicit `label_selector`, and rejects forbidden node/control-plane
scenarios (`etcd`, `openshift-apiserver`, `openshift-kube-apiserver`, node/
zone/time/PVC/cluster/network outage keys). Live scenario is app-level
`pod_disruption_scenarios` (`account-service`, `kill: 1`); cluster-level chaos
is deferred until a dedicated non-prod cluster or isolated node pool exists.

## Promotion

```bash
rtk tkn pipeline start payu-deploy-gitops-pipeline -n payu-cicd \
  -w name=source,claimName=tekton-workspace-pvc \
  -p service-name=<service> -p environment=preprod \
  -p image-digest=<uat-sha256-digest> -p push-changes=true \
  -p environment-base-url=http://gateway-service.payu-preprod.svc:8080
```

Validation boleh memakai `push-changes=false`, tetapi CAB evidence harus berasal
dari run yang benar-benar melakukan immutable promotion dan Git write-back.

## Evidence and go/no-go

```bash
rtk tkn pipelinerun list -n payu-cicd -l type=deploy,environment=preprod
rtk oc get taskrun -n payu-cicd -l tekton.dev/pipelineRun=<pipelinerun>
rtk oc get istag -n payu-preprod | rtk rg '<service>|sha256-'
rtk oc get deployment cerberus -n payu-preprod
rtk oc get job kraken-run -n payu-preprod
rtk oc get applications.argoproj.io data-preprod payu-preprod -n openshift-gitops
rtk oc get deployments,pods -n payu-preprod
rtk oc get events -n payu-preprod --field-selector type=Warning --sort-by=.lastTimestamp | rtk tail -80
```

Go hanya bila digest provenance, pen-test/security result, Argo sync, Cerberus,
Kraken, workload health, dan rollback digest lengkap. Jangan mengubah verdict
chaos secara manual.

## Abort and rollback

Abort bila Vault/identity tidak ready, any data integrity/migration error,
Kraken report gagal, Cerberus tidak healthy, image digest mismatch, atau
warning baru tidak terjelaskan. Simpan seluruh evidence sebelum cleanup.

```bash
rtk tkn pipeline start payu-rollback-pipeline -n payu-cicd \
  -w name=source,claimName=tekton-workspace-pvc \
  -p service-name=<service> -p environment=preprod \
  -p image-digest=<last-known-good-sha256> -p push-changes=true
```

Fallback adalah Git revert. Jangan menghapus CNPG, Kafka, cache, broker, atau
PVC sebagai shortcut rollback.
