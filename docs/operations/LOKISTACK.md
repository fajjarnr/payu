# LokiStack for Centralized Log Management

> **Status live sandbox2214 (2026-12-26):** OpenShift Logging 6.6.4 + Loki Operator 6.6.4 terpasang AllNamespaces di `openshift-logging`; LokiStack `loki` (1x.small, schema v13, `gp3-csi`) **Ready**; ObjectBucketClaim `payu-loki` Bound dan Secret runtime `loki-storage` dibentuk dari OBC (tidak ada kredensial di Git); `ClusterLogForwarder` `payu-log-forwarder` (`observability.openshift.io/v1`) **Ready** meneruskan log `application`, `infrastructure`, dan `audit` ke Loki; query log audit via gateway berhasil. `kustomization.yaml` di `infrastructure/platform/observability/logging/` merender 6 resource (`oc kustomize`). Catatan: Logging 6.6 tidak lagi memiliki CRD `ClusterLogging`; collector dikendalikan `ClusterLogForwarder` v1.

## Overview

LokiStack is an OpenShift-native implementation of Loki, a horizontally-scalable, highly-available, multi-tenant log aggregation system inspired by Prometheus. This deployment provides centralized log management for the PayU Digital Banking Platform.

## Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                      OpenShift Cluster                          │
│                                                                  │
│  ┌──────────────┐    ┌──────────────┐    ┌──────────────┐      │
│  │   PayU Apps  │    │   PayU Apps  │    │   PayU Apps  │      │
│  │  (Services)  │    │  (Services)  │    │  (Services)  │      │
│  └──────┬───────┘    └──────┬───────┘    └──────┬───────┘      │
│         │                   │                   │              │
│         └───────────────────┼───────────────────┘              │
│                             │                                   │
│                    ┌────────▼────────┐                         │
│                    │  Vector Agent    │                         │
│                    │  (Log Collector) │                         │
│                    └────────┬─────────┘                         │
│                             │                                   │
│                    ┌────────▼────────┐                         │
│                    │ClusterLogForward│                         │
│                    │      er         │                         │
│                    └────────┬────────┘                         │
│                             │                                   │
│  ┌──────────────────────────▼──────────────────────────┐      │
│  │              LokiStack (openshift-logging)          │      │
│  │                                                       │      │
│  │  ┌──────────┐  ┌──────────┐  ┌──────────┐           │      │
│  │  │ Gateway  │  │ Distrib  │  │ Ingester │           │      │
│  │  └──────────┘  └──────────┘  └──────────┘           │      │
│  │       │              │              │                 │      │
│  │       └──────────────┼──────────────┘                 │      │
│  │                      │                               │      │
│  │  ┌──────────┐  ┌─────▼──────┐  ┌──────────┐         │      │
│  │  │  Querier │  │ QueryFrnt │  │  Ruler   │         │      │
│  │  └──────────┘  └────────────┘  └──────────┘         │      │
│  │                       │                                │      │
│  │              ┌────────▼────────┐                       │      │
│  │              │   S3 Storage    │                       │      │
│  │              │   (Object Store) │                      │      │
│  │              └─────────────────┘                       │      │
│  └───────────────────────────────────────────────────────┘      │
│                                                                  │
│  ┌──────────────┐                                              │
│  │   Grafana    │ ◄─── Query logs via UI                       │
│  └──────────────┘                                              │
└────────────────────────────────────────────────────────────────┘
```

## Components

### 1. **LokiStack** (Operator)
- **Gateway**: HTTP ingress point for Loki API
- **Distributor**: Handles incoming log streams
- **Ingester**: Processes and stores log data
- **Querier**: Executes LogQL queries
- **QueryFrontend**: Queues and accelerates queries
- **Ruler**: Evaluates alert rules
- **Compactor**: Manages index compaction

### 2. **ClusterLogForwarder**
- Forwards logs from OpenShift to LokiStack
- Supports: Application logs, Infrastructure logs, Audit logs
- Uses Vector as the log collector

### 3. **ClusterLogging**
- Manages log collection pipeline
- Configures log collection for all namespaces

### 4. **Storage**
- Object storage (S3-compatible) for log data
- Configurable retention period (default: 30 days)

## Deployment

### Prerequisites

- OpenShift 4.10 or higher
- `oc` CLI installed and configured
- S3-compatible object storage (e.g., OpenShift Data Foundation)
- Appropriate permissions to create namespaces and CRDs

### Quick Start

```bash
# Deploy namespace, AllNamespaces OperatorGroup + Logging 6.6/Loki Operator
# subscriptions, OBC, LokiStack, collector RBAC, and ClusterLogForwarder
oc apply -k infrastructure/platform/observability/logging

# Check operator + workload status
oc get subscription,operatorgroup -n openshift-logging
oc get lokistack loki clusterlogforwarder payu-log-forwarder -n openshift-logging
```

Storage credentials are never stored in Git: the `ObjectBucketClaim` creates the
bucket and its runtime Secret, then the `loki-storage` Secret keys expected by
LokiStack (`endpoint`, `bucketnames`, `access_key_id`, `access_key_secret`,
`region`, `insecure`, `s3forcepathstyle`) are assembled live from that Secret.

### Manual Deployment

```bash
# 1. Namespace (no app.kubernetes.io/part-of=payu label) + operators
oc apply -f infrastructure/platform/observability/logging/logging-namespace.yaml
oc apply -f infrastructure/platform/observability/logging/logging-operator.yaml

# 2. Wait for both 6.6.4 CSVs
oc get csv -n openshift-logging | grep -E 'cluster-logging|loki-operator'

# 3. Provision Noobaa bucket (OBC) and assemble runtime loki-storage Secret
oc apply -f infrastructure/platform/observability/logging/lokistack-obc.yaml
# copy AWS_ACCESS_KEY_ID/AWS_SECRET_ACCESS_KEY + bucketName from OBC Secret into
# openshift-logging/loki-storage (fields documented above), never into Git

# 4. Deploy LokiStack + collector RBAC + ClusterLogForwarder (observability v1)
oc apply -f infrastructure/platform/observability/logging/lokistack.yaml
oc apply -f infrastructure/platform/observability/logging/cluster-logging-rbac.yaml
oc apply -f infrastructure/platform/observability/logging/clusterlogforwarder.yaml

# 5. Wait for readiness
oc wait --for=condition=Ready lokistack/loki -n openshift-logging --timeout=600s
oc wait --for=condition=Ready clusterlogforwarder.observability.openshift.io/payu-log-forwarder -n openshift-logging --timeout=300s
```

To remove the stack: `oc delete -k infrastructure/platform/observability/logging`.

## Configuration

### S3 Storage

`lokistack-obc.yaml` provisions the Noobaa bucket via ObjectBucketClaim; no S3
credentials are committed to Git. Assemble the runtime `openshift-logging/loki-storage`
Secret from the bound OBC Secret (`AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`)
and the OBC `bucketName`:

```yaml
stringData:
  endpoint: http://s3.openshift-storage.svc
  access_key_id: <OBC AWS_ACCESS_KEY_ID>
  access_key_secret: <OBC AWS_SECRET_ACCESS_KEY>
  bucketnames: payu-loki-9l5kc
  region: us-east-1
  insecure: "true"
  s3forcepathstyle: "true"
```

### Log Retention

Modify retention settings in `lokistack.yaml`:

```yaml
spec:
  limits:
    global:
      retention:
        days: 30  # Change to desired retention period
```

### Ingestion Limits

Adjust ingestion limits based on your needs:

```yaml
spec:
  limits:
    global:
      ingestion:
        ingestionBurstSize: 16
        ingestionRate: 16
        perStreamRateLimit: 20
        perStreamRateLimitBurst: 40
```

Fields are integer MB units in the LokiStack v1 CRD. LokiStack ruler rules are
enabled (`spec.rules.enabled: true`) and discover PrometheusRule/AlertingRule
resources in namespaces labeled `app.kubernetes.io/part-of: payu`.

## Usage

### Querying Logs via CLI

```bash
# Port-forward to Loki gateway
oc port-forward -n openshift-logging svc/loki-gateway-http 3100:3100

# Query logs using curl
curl -s -G http://localhost:3100/loki/api/v1/query_range \
  --data-urlencode 'query={app_kubernetes_io_part_of="payu"}' \
  --data-urlencode 'start=2024-01-01T00:00:00Z' \
  --data-urlencode 'end=2024-01-02T00:00:00Z' \
  --data-urlencode 'limit=100'
```

### Querying Logs via Grafana

1. Access Grafana via OpenShift Console or Route
2. Navigate to Explore
3. Select Loki datasource
4. Write LogQL queries, e.g.:
   ```logql
   {app_kubernetes_io_part_of="payu", level="error"} | logfmt
   ```

### LogQL Examples

```logql
# All PayU application logs
{app_kubernetes_io_part_of="payu"}

# Error logs from account-service
{namespace="payu", app="account-service", level="error"}

# 5xx errors with latency
{level="error"} |= "5xx" | unwrap duration

# Top 10 error messages
topk(10, sum by (message) (count_over_time({level="error"}[5m])))

# Logs containing specific pattern
{app_kubernetes_io_part_of="payu"} |= "database"

# Service downtime (no logs in last 5m)
absent({namespace="payu", app="account-service"}[5m])
```

## Monitoring

### LokiStack Status

```bash
# Check LokiStack health
oc get lokistack loki -n openshift-logging -o yaml

# Check pods
oc get pods -n openshift-logging -l app.kubernetes.io/name=loki

# Check logs
oc logs -n openshift-logging deployment/loki-ingester
```

### Metrics

LokiStack exposes Prometheus metrics:

- `loki_distributor_lines_received_total`: Total log lines received
- `loki_ingester_streams_created_total`: Total streams created
- `loki_querier_queries_total`: Total queries executed
- `loki_request_duration_seconds`: Request latency

Access metrics:

```bash
oc port-forward -n openshift-logging svc/loki-gateway-http 3100:3100
curl http://localhost:3100/metrics
```

## Troubleshooting

### Logs Not Appearing

1. Check ClusterLogForwarder status:
   ```bash
   oc get clusterlogforwarder payu-log-forwarder -n openshift-logging -o yaml
   ```

2. Check Vector logs:
   ```bash
   oc logs -n openshift-logging -l component=collector
   ```

3. Verify LokiStack is healthy:
   ```bash
   oc get lokistack loki -n openshift-logging
   ```

### High Memory Usage

Increase resource limits in `lokistack.yaml`:

```yaml
spec:
  template:
    ingester:
      replicas: 2
      resources:
        requests:
          cpu: 100m
          memory: 512Mi
        limits:
          cpu: 1000m
          memory: 2Gi
```

### Slow Queries

1. Add more querier replicas
2. Increase query parallelism:
   ```yaml
   spec:
     limits:
       maxQueryParallelism: 32
   ```

### Storage Issues

1. Check S3 connectivity:
   ```bash
   oc logs -n openshift-logging deployment/loki-ingester | grep -i s3
   ```

2. Verify storage secret credentials
3. Check bucket permissions

## Security

### TLS

- LokiStack gateway is exposed via OpenShift Route with TLS termination
- Internal communication uses TLS certificates

### RBAC

- ServiceAccount: `logcollector` in `openshift-logging`
- ClusterRoleBindings: `collect-audit-logs`, `collect-application-logs`,
  `collect-infrastructure-logs`, `logging-collector-logs-writer`
- `ClusterLogForwarder` authenticates to LokiStack with a projected
  `serviceAccount` token (`lokiStack.authentication.token.from: serviceAccount`)

### Secrets

- `loki-storage`: S3 storage credentials assembled at runtime from the Noobaa OBC
  (not stored in Git)
- No static `loki-token` Secret is needed in Logging 6.6; collector auth uses the
  bound service-account token

## Scaling

### Horizontal Scaling

Increase replicas in `lokistack.yaml`:

```yaml
spec:
  template:
    ingester:
      replicas: 3  # Increase for higher throughput
    querier:
      replicas: 2  # Increase for parallel queries
```

### Size Tiers

Change LokiStack size:

- `1x.small`: Small deployments
- `1x.medium`: Medium deployments
- `1x.large`: Large deployments

```yaml
spec:
  size: 1x.medium
```

## Backup & Recovery

### Backup

LokiStack data is stored in S3. Configure S3 bucket versioning and lifecycle policies:

```yaml
# Example S3 lifecycle policy
{
  "Rules": [
    {
      "Id": "LokiLogRetention",
      "Status": "Enabled",
      "Expiration": {
        "Days": 90
      }
    }
  ]
}
```

### Recovery

To restore from backup:

1. Create new S3 bucket with backup data
2. Update the runtime `openshift-logging/loki-storage` Secret endpoint/bucket credentials
3. Redeploy LokiStack

## Testing

Run LokiStack tests:

```bash
# Run all LokiStack tests
pytest tests/infrastructure/test_lokistack.py -v

# Run specific test
pytest tests/infrastructure/test_lokistack.py::TestLokiStackInfrastructure::test_lokistack_yaml_valid -v

# Run with coverage
pytest tests/infrastructure/test_lokistack.py --cov=. --cov-report=html
```

## Cleanup

```bash
# Delete LokiStack resources applied via kustomize
oc delete -k infrastructure/platform/observability/logging

# Or delete the whole logging namespace (also removes LokiStack/ClusterLogging CRs)
oc delete namespace openshift-logging
```

## References

- [Loki Documentation](https://grafana.com/docs/loki/latest/)
- [LokiStack Operator](https://docs.openshift.com/container-platform/4.12/logging/cluster-logging-loki.html)
- [LogQL Reference](https://grafana.com/docs/loki/latest/query/)
- [OpenShift Logging](https://docs.openshift.com/container-platform/4.12/logging/)

## Support

For issues or questions:
- Check LokiStack logs in OpenShift
- Review LokiStack status and conditions
- Consult OpenShift documentation
- Check PayU operations runbook

---

**Last Updated:** December 26, 2026
