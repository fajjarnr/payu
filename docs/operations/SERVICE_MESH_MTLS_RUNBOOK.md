# Runbook — Red Hat Service Mesh 3.4 & mTLS (Istio/Sail)

> Manual operasional deployment mesh dan penegakan mTLS per environment.
> Sumber kebenaran manifest: `infrastructure/platform/mesh/` (base + overlays
> per env) dan `scripts/mesh/deploy.sh`. Dokumen ini melengkapi
> `infrastructure/platform/mesh/README.md` (layout manifest, legacy assets,
> Kiali) dan konteks arsitektur di `docs/architecture/DEVSECOPS_ARCHITECTURE.md`.
> Keputusan mTLS-via-Istio (aplikasi tetap PLAINTEXT): ADR-0037.

> **Status live sandbox147 (2026-12-18)**: Mesh PayU **belum diterapkan** di `payu-dev`. Live cluster masih SM2: CSV `servicemeshoperator.v2.6.7` + `kiali-operator.v2.33.3`; SMCP OpenDataHub `data-science-smcp` (`istio-system`, 5/5 ComponentsReady) + SMMR `default` member tunggal `redhat-ods-applications-auth-provider` + `PeerAuthentication default` STRICT di `istio-system` (PayU bukan member mesh); resource `istios.sailoperator.io`/`istiocnis.sailoperator.io` tidak ada; `oc get peerauthentication,authorizationpolicy -n payu-dev` kosong; **0 pod `payu-dev` memakai sidecar `istio-proxy`** (32 deployment Ready tanpa injeksi). `istio-system` hanya berisi pod SM2 data-science non-PayU (`istiod-data-science-smcp`, ingress/egress gateway) + `PeerAuthentication/default` STRICT (bukan milik PayU). Semua klaim verifikasi live 2026-12-09 / TERAPPLIED / OCP 5.0.4 dan host lama (`*.apps.payu.ocp.fajjjar.my.id`, `api-dev.apps.fajjjar.my.id`) di bawah adalah **snapshot historis, BUKAN status live sandbox147**. Host dev live: `payu-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com` / `api-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com`. **Jangan deploy/restart mesh PayU sampai keputusan versi SM (SM2 vs SM3) selesai.**

## 1. Arsitektur yang ter-deploy

| Komponen | Bentuk | Bukti/identitas |
|---|---|---|
| Operator | Subscription `servicemeshoperator3` channel `stable-3.4` → CSV `servicemeshoperator3.v3.4.5` | `infrastructure/foundation/cluster-operators/subscriptions.yaml` |
| Control plane | CR `Istio` (`sailoperator.io/v1`, name `default`, ns `istio-system`, `spec.version: v1.30.5`, profile `default`) → Deployment `istiod` | `mesh/base/service-mesh.yaml`; status CR `Healthy` |
| CNI plugin | CR `IstioCNI` (`default`, ns `istio-cni`) → DaemonSet `istio-cni-node` (1 pod/node) | `mesh/base/istio-cni.yaml`; redirect iptables tanpa init privileged |
| Console | CR `Kiali` + `OSSMConsole` (`base/kiali.yaml`, di luar kustomisasi base) | Perlu subscription `kiali-ossm` (sudah terinstall dari foundation) |
| Policy per env | `PeerAuthentication` + `DestinationRule` + `AuthorizationPolicy` namespace-scoped | `mesh/overlays/<env>/` — **tidak ada** policy mesh-wide di `istio-system` (sengaja, lihat §5) |

**Model injection Istio 1.30 / SM 3.4 (penting; snapshot historis verifikasi 2026-12-09, bukan status live sandbox147):**
proxy disuntikkan sebagai **native sidecar** — muncul di `spec.initContainers`
(`istio-validation` + `istio-proxy` dengan `restartPolicy: Always`), bukan di
`spec.containers`. Pod meshed berstatus `2/2` (app + native proxy). Jangan
menyimpulkan "proxy tidak jalan" dari absennya `istio-proxy` di containers;
cek `status.initContainerStatuses` (state `running`, `ready=true`) dan
`sidecar.istio.io/status` annotation (`containers: null` adalah normal untuk
native sidecar). Admin Envoy dapat diakses dari container aplikasi:
`curl http://localhost:15000/config_dump` (node id
`sidecar~<pod-ip>~<pod>.<ns>~<ns>.svc.cluster.local` membuktikan proxy hidup).

**Siapa yang meshed:** workload dengan anotasi
`sidecar.istio.io/inject: "true"` di `infrastructure/workloads/base/<svc>/kustomization.yaml`
— 25 file `kustomization.yaml` di `infrastructure/workloads/base` (snapshot historis 2026-12-09: 25 deployment meshed di `payu-dev`; live 2026-12-18: 0). Sengaja **tidak** meshed: 5 simulator
(`bi-fast`, `biller`, `dukcapil`, `qris`, `va`) dan pod data/platform
(CNPG, Kafka, cache, broker) — tidak di-restart paksa untuk mesh; endpoint
tanpa sidecar dilayani auto-mTLS passthrough (lihat §4).

## 2. Prasyarat

1. Operator SM3 + Kiali terinstall (`oc get csv -n openshift-operators | grep -E 'servicemesh|kiali'` → `Succeeded`).
2. Namespace environment tujuan sudah ada (foundation namespaces).
3. Workload environment sudah ter-deploy (sidecar hanya muncul pada pod baru).
4. GitOps bootstrap (bila memakai Argo): RBAC supplement controller sudah
   ter-apply dan memory application-controller cukup — lihat MOP shared
   §Fresh-cluster deviations + L-509. Tanpa itu sync mesh akan `forbidden`/`OOMKilled`.

## 3. Urutan deploy (per environment)

Ikuti urutan ini persis; jangan memasang policy STRICT sebelum sidecar hidup.

```bash
# 0. Render + dry-run (wajib; kesalahan render harus ketahuan di sini)
oc kustomize infrastructure/platform/mesh
oc kustomize infrastructure/platform/mesh/overlays/payu-dev
oc apply --server-side --dry-run=server -k infrastructure/platform/mesh

# 1. Control plane (sekali per cluster)
oc apply -k infrastructure/platform/mesh
oc get istios.sailoperator.io -n istio-system        # STATUS Healthy
oc rollout status deployment/istiod -n istio-system
oc rollout status daemonset/istio-cni-node -n istio-cni   # semua node Available

# 2. Policy environment (dev contoh; ganti path per env)
oc apply -k infrastructure/platform/mesh/overlays/payu-dev

# 3. Restart workload teranotasi agar pod baru terinjection
for d in $(oc get deployment -n payu-dev -o name); do
  # lewati deployment operator-managed di namespace yang sama (mis. kafka-entity-operator)
  oc rollout restart "$d" -n payu-dev
  oc rollout status "$d" -n payu-dev --timeout=180s
done

# 4. Dev saja: telemetry (ServiceMonitor Envoy+istiod ke Prometheus cluster)
oc apply -k infrastructure/platform/mesh/telemetry

# 5. Console (sekali per cluster, terpisah dari base)
oc apply -f infrastructure/platform/mesh/base/kiali.yaml
```

atau sekaligus via skrip kanonik (step 1–4 dev; snapshot historis OCP
5.0.4: step 3 ingress **belum** dipakai — host Route saat itu masih
domain lama `api-dev.apps.fajjjar.my.id`, lihat §7; host live kini
`api-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com`):

```bash
scripts/mesh/deploy.sh -e dev            # semua step dev
scripts/mesh/deploy.sh -e sit -s 2       # hanya policy sit
scripts/mesh/deploy.sh -e dev -d         # dry-run
```

**Mengapa policy (step 2) sebelum restart (step 3) aman:** `PeerAuthentication`
hanya ditegakkan proxy; pod lama tanpa sidecar tidak terpengaruh. Pod baru
setelah restart langsung lahir di bawah posture target — tidak ada jendela
pod meshed-tanpa-policy.

## 4. Posture per environment (sumber: file overlay; snapshot historis verifikasi 2026-12-09, bukan status live)

| Env | Overlay | Mode | Catatan |
|---|---|---|---|
| `payu-dev` | `overlays/payu-dev/` | **STRICT** (`strict-mtls`) + exception PERMISSIVE port 8080 untuk `web-app`, `analytics-service` | Router di luar mesh (tanpa identitas SPIFFE) hanya boleh plaintext ke dua service ber-Route langsung. `AuthorizationPolicy`: `deny-all` + `allow-mesh-and-gateway` + `allow-direct-routes`. |
| `payu-sit` | `overlays/payu-sit/` | PERMISSIVE (`permissive-mtls`) | Menyusul dev setelah dev stabil |
| `payu-uat` | `overlays/payu-uat/` | STRICT + `edge-plaintext-8080` | |
| `payu-preprod` | `overlays/payu-preprod/` | STRICT + `edge-plaintext-8080` | |
| `payu` (prod) | `overlays/payu/` | STRICT | Repo-only sampai bootstrap prod |

Perilaku campuran yang **diharapkan** (bukan bug) — snapshot historis verifikasi 2026-12-09 (bukan status live sandbox147):

- Meshed → meshed: mTLS wajib (STRICT). Plaintext dari pod non-mesh ke pod
  meshed **ditolak** (koneksi reset, `curl` exit 56).
- Meshed → endpoint tanpa sidecar (CNPG/Kafka/Keycloak/cache/simulator):
  auto-passthrough plaintext — Istio hanya mengoriginate TLS ke endpoint
  yang terdaftar sebagai workload bersidecar. Database/Kafka tetap dilindungi
  TLS-nya sendiri (CNPG client/replication cert; listener TLS Kafka).
- Kubelet probes & scrape Prometheus: di-rewrite ke port uncaptured
  `:15020` / `:15090` — tidak pernah dievaluasi policy.
- `DestinationRule` dev: satu wildcard `*.payu-dev.svc.cluster.local`
  (connectionPool + outlierDetection saja). **Dilarang** menambah retry di
  level mesh: retry idempotent dimiliki grpc-starter; retry mesh pada mutasi
  wallet berisiko double-spend (dedup hanya via `referenceId` di aplikasi).

## 5. Larangan keras

- **Jangan** membuat `PeerAuthentication` di `istio-system` (mesh root):
  berlaku mesh-wide dan mengikat namespace sibling (dev mengikat sit/uat).
  Posture hanya boleh namespace-scoped per env. Juga jangan menambahkan
  `base/peer-authentication.yaml` (legacy Maistra, berisi STRICT mesh-wide)
  ke kustomisasi mana pun.
- **Jangan** menambahkan override `images:` pada CR `Istio` — Sail operator
  mengisi registry Red Hat (hub/tag/digest) sendiri untuk `spec.version`.
- **Jangan** `oc scale` / edit manual Deployment `istiod` atau DaemonSet CNI
  untuk tuning — ubah lewat CR (`spec.values`, `spec.controller` analog untuk
  Argo) agar tidak di-reconcile balik operator.
- **Jangan** menembak STRICT ke environment yang workload-nya belum
  ter-restart dengan sidecar (traffic plaintext antar-pod meshed akan putus).

## 6. Verifikasi (setelah tiap env)

```bash
# Control plane
oc get istios.sailoperator.io -n istio-system        # Healthy, READY 1
oc get istiocnis.sailoperator.io -n istio-cni        # Healthy
oc rollout status daemonset/istio-cni-node -n istio-cni

# Policy
oc get peerauthentication,authorizationpolicy,destinationrule -n payu-dev

# Sidecar: hitung native sidecar (bukan spec.containers!)
oc get pods -n payu-dev -o json | jq '[.items[] | select(.spec.initContainers[]?.restartPolicy=="Always" and .spec.initContainers[]?.name=="istio-proxy")] | length'
# Proxy hidup: dari container aplikasi (proxy native sidecar berbagi netns)
oc exec -n payu-dev deploy/<svc> -c app -- pilot-agent request GET config_dump >/dev/null && echo proxy-ok

# Perilaku mTLS
oc exec -n payu-dev deploy/<svc-a> -c app -- curl -sk http://<svc-b>:8080/actuator/health/readiness   # meshed->meshed: 200
oc exec -n payu-dev deploy/<simulator> -- curl -sk http://<svc-meshed>:8080/actuator/health/readiness  # plain->meshed STRICT: gagal/reset
oc exec -n payu-dev deploy/<svc> -c app -- curl -sk http://payu-keycloak-service.payu-sso:8080/realms/payu/.well-known/openid-configuration  # meshed->plain: 200

# Service tetap sehat di belakang mesh
curl -sk -o /dev/null -w '%{http_code}\n' https://payu-dev.apps.cluster-ztkm9.ztkm9.sandbox147.opentlc.com/id   # web route: 200
scripts/deployment/verify-deployment.sh   # NAMESPACE=payu-dev
```

**Snapshot historis penerapan pertama** di cluster baru (snapshot historis OCP 5.0.4, 2026-12-09; bukan status live sandbox147): control
plane `Healthy` v1.30.5; 25 pod native-sidecar; ketiga uji perilaku di atas
lulus (200 / reset / 200); telemetry `payu-mesh-sidecars`+
`payu-mesh-istiod` ter-apply.

## 7. Deviasi & gap yang diketahui

- **Snapshot historis — Ingress mesh (step 3) TERAPPLIED di cluster OCP 5.0.4 (2026-12-09; bukan status live sandbox147)** setelah
  repoint dari domain lama: host Route + HTTPRoute kini
  `api-dev.apps.payu.ocp.fajjjar.my.id`, dan NetworkPolicy router kini
  memfilter label `deployment-ingresscontroller: default` (cluster ini tidak
  punya shared-ingress controller — selector lama `shared-ingress` akan
  memblokir router). Gateway `payu-public-gateway` `Accepted+Programmed=True`,
  HTTPRoute `Accepted+ResolvedRefs=True`. Bukti trafik: `/api/v1` → 401 dari
  `gateway-service` (tembus router→gateway→service via mTLS), path simulator
  publik → **403 RBAC** (`deny-public-simulator-paths` bekerja),
  `/q/openapi` → 404 (endpoint manajemen tidak terekspos).
- **Snapshot historis — Kiali console TERAPPLIED (2026-12-09; bukan status live sandbox147)**: `oc apply -f mesh/base/kiali.yaml`
  → CR `Running=True Successful=True`, deployment `kiali` rolled out, Route
  `kiali-istio-system.apps.payu.ocp.fajjjar.my.id` admitted (200; 503 sesaat
  saat propagasi endpoint adalah normal), `/api` dan `/healthz` 200 via
  service, browser ter-redirect ke login OpenShift OAuth
  (`client_id=kiali-istio-system`).
- **Legacy assets** di `mesh/base/` (Maistra 2.x: `control-plane.yaml`,
  `gateway.yaml`, `destination-rules.yaml`, `ratelimit-service.yaml`,
  `security-headers.yaml`, `gateway-api/`, `peer-authentication.yaml`,
  `certs/`) **tidak** ter-apply oleh kustomisasi base — daftar rework-nya ada
  di `mesh/README.md` §Legacy. Jangan mengaktifkannya tanpa rework SM 3.4.
- **Dual-layer Argo** (env root app + per-service app mengelola Deployment
  yang sama) menimbulkan churn rollout sesaat saat adopsi pertama; tren
  readiness antar-check lebih dipercaya daripada snapshot tunggal.

## 8. Jebakan secret client Keycloak (401 `unauthorized_client`)

Rantai sinkronisasi: Password generator ESO (`payu-dev`) → ExternalSecret
identity (`payu-sso`) → job `keycloak-client-secret-sync` meneruskan nilai
yang sama ke Keycloak. Generator menghasilkan **password baru pada setiap
reconcile**, sehingga refresh default/OnChange merotasi secret `payu-dev`
tiap siklus dan mendesync ketiga ujung (gejala: token HTTP 401 walau
masing-masing secret "ada"). Penguncian dev saat ini:
`refreshPolicy: Periodic` + `refreshInterval: 8760h` pada
`keycloak-client-secret-generator.yaml` (rotasi tahunan; bump anotasi
`payu.io/secret-generation-revision` untuk rotasi manual yang disengaja).
**Update 2026-12-27 — promotion (sit/uat/preprod/prod):** secret client
Keycloak tidak lagi memakai ESO generator; VaultStaticSecret
`payu-keycloak-client-secrets` membaca `secret/payu/<env>/keycloak/clients`
(VSO), dan perubahan nilai harus lewat rotasi Vault + sinkronisasi job
`keycloak-client-secret-sync` ke realm. Jangan menambah kembali generator ESO
di overlay promosi (dual-owner drift).

Prosedur konvergensi setelah rotasi apa pun:

1. `oc annotate externalsecret payu-keycloak-client-secrets -n payu-sso external-secrets.io/force-resync=true --overwrite`
   (paksa `payu-sso` ← `payu-dev`; verifikasi hash kedua secret sama via
   `oc get secret ... -o json | sha256sum` — jangan tampilkan nilainya).
2. Terapkan ulang job sinkronisasi:
   `oc apply -k infrastructure/platform/identity/overlays/dev` tidak cukup
   bila job sudah terhapus sebagai hook Argo — ekstrak objek Job
   `keycloak-client-secret-sync` dari render overlay lalu `oc apply -f -`;
   tunggu `condition=complete` dan log "converged".
3. Restart deployment konsumen (`auth-service`, `partner-service` — pemindai
   `secretKeyRef` pada `payu-keycloak-client-secrets`) agar env terbaca ulang.
4. Uji: client_credentials grant dengan secret dari `payu-dev` harus HTTP 200.

## 9. Rollback

1. Longgarkan posture dulu: hapus policy env (atau ganti mode ke PERMISSIVE)
   — `oc delete -k infrastructure/platform/mesh/overlays/payu-dev`
   (urutan: policy sebelum menyentuh sidecar; pod lama tetap berjalan).
2. Cabut injection: hapus anotasi `sidecar.istio.io/inject` dari
   `workloads/base/<svc>/kustomization.yaml` (Git), commit, lalu
   `oc rollout restart` deployment terkait; Argo selfHeal akan mendistribusikan.
3. Control plane (paling akhir, hanya bila mesh dibongkar total):
   `oc delete -k infrastructure/platform/mesh` — pastikan tidak ada workload
   meshed yang tersisa; namespace `istio-system`/`istio-cni` tertinggal
   dibersihkan manual setelah CR terhapus dan finalizer selesai.

## 10. Troubleshooting cepat

| Gejala | Penyebab umum | Cek pertama |
|---|---|---|
| CR `Istio` status `IstioCNINotHealthy` | DaemonSet CNI belum Available di semua node | `oc rollout status ds/istio-cni-node -n istio-cni`; event pod CNI |
| Pod `Init:0/1` lama / proxy probe 15021 gagal sesaat | Native sidecar sedang start (normal <1 mnt) | `status.initContainerStatuses` state `running`; jangan kill |
| Semua pod meshed not-ready, probe connection refused | Proxy mati tapi app hidup (probes ter-rewrite ke :15020 tak terlayani) | `curl localhost:15000/config_dump` dari app container; log `istio-proxy` (`-c istio-proxy`) |
| Plaintext ke service meshed reset | Memang STRICT — bukan outage | Uji dari pod meshed; bila butuh akses non-mesh, pakai jalur route/gateway sesuai §4 |
| Traffic ke DB/Kafka/KC plaintext gagal setelah STRICT | Endpoint tujuan ternyata bersidecar tapi policy sumber melarang | `oc get peerauthentication -n <ns-tujuan>`; cek `allow-*` di ns sumber |
| Token OIDC 401 `unauthorized_client` | Desync rantai secret (§8) | Hash-compare secret `payu-dev` vs `payu-sso`; status ES kedua ns |
| Login web langsung gagal / `error=invalid_state` di UI | Authorization request ditolak KC dengan `invalid_scope` (scope `profile`/`email` tidak ada di realm hasil RealmImport atau tidak ter-assign ke client `payu-web-app`) — lihat L-512 | `oc get keycloakrealmimport` + Admin API: daftar client-scopes realm & `defaultClientScopes` client; bedah redirect chain (`/api/auth/authorize` → lokasi KC) |
| Argo sync `forbidden ... cannot patch` | RBAC supplement belum ter-apply | §2 prasyarat 4; `oc auth can-i patch services --as=system:serviceaccount:openshift-gitops:openshift-gitops-argocd-application-controller -n <ns>` |
| Controller OOMKilled | Memory default 2Gi untuk ratusan Application | Naikkan `spec.controller.resources` di ArgoCD CR (Git: `argocd-cr.yaml`) |
