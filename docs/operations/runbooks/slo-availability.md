# Runbook: SLO Availability Breach
>
> **Status live sandbox147 (2026-12-18) — ERRATA:** runbook ini target/historis untuk namespace `payu` (production), yang di live sandbox147 masih kosong (`oc get deploy,svc,pods -n payu` → `No resources found`; production terblokir `DEPLOY-ENV-001`). Workload live ada di non-prod: `payu-dev` 32/32 deployment Ready, `payu-sit`/`payu-uat`/`payu-preprod` 33/33 Ready. Endpoint `http://prometheus.payu.svc:9090` tidak ada live; monitoring cluster ada di namespace `openshift-monitoring` service `prometheus-k8s` (port 9091/9092). Perintah `DeploymentConfig`/`dc/` (`oc scale dc/...`, `oc patch deploymentconfig`, `oc rollout cancel dc/...`) tidak berlaku: repo tidak punya manifest `kind: DeploymentConfig` dan seluruh workload PayU memakai `apps/v1` `Deployment` (`oc scale deployment/...`). Jangan patch/scale/hapus namespace `payu` (prod) tanpa persetujuan; sesuaikan namespace dan API ke non-prod + `Deployment`/PromQL live sebelum menjalankan perintah di bawah. Body target/historis dipertahankan.

## Alert Information
- **Alert Name**: `SLOAvailabilityBreached`
- **Severity**: Critical
- **SLO Target**: 99.9% availability (43.2 minutes downtime per month)
- **Team**: Platform Team

## Summary
Service availability has dropped below the 99.9% threshold over a 30-day rolling window. This is a critical incident that requires immediate attention.

## Initial Diagnosis

### 1. Check Affected Services
```bash
# Get all services with availability issues
oc get pods -n payu -l app=payu --field-selector=status.phase!=Running

# Check service availability metrics
curl -s http://prometheus.payu.svc:9090/api/v1/query \
  -d 'query=avg_over_time(rate(up{job=~"payu-.*"}[30d]))' | jq '.data.result[] | {service: .metric.job, availability: .value[1]}'
```

### 2. Identify Root Cause
```bash
# Check for recent pod restarts
oc describe pods -n payu -l app=payu | grep -A 10 "Restart Count"

# Check for OOMKilled events
oc get events -n payu --field-selector reason=OOMKilling

# Check node health
oc get nodes
oc describe nodes | grep -A 5 "Conditions:"
```

## Troubleshooting Steps

### Step 1: Verify Infrastructure Health
```bash
# Check PostgreSQL connectivity
oc exec -n payu -it $(oc get pods -n payu -l app=postgresql -o name | head -1) -- \
  pg_isready -U postgres

# Check Redis connectivity
oc exec -n payu -it $(oc get pods -n payu -l app=redis -o name | head -1) -- \
  redis-cli ping

# Check Kafka connectivity
oc exec -n payu -it $(oc get pods -n payu -l app=kafka -o name | head -1) -- \
  kafka-broker-api-versions --bootstrap-server localhost:9092
```

### Step 2: Check Application Logs
```bash
# Get logs from failing pods
oc logs -n payu $(oc get pods -n payu -l app=payu,service=account-service -o name | head -1) --tail=100

# Check for error patterns
oc logs -n payu $(oc get pods -n payu -l app=payu,service=account-service -o name | head -1) | \
  grep -i "error\|exception\|failed" | tail -20
```

### Step 3: Verify Resource Availability
```bash
# Check resource quotas
oc describe quota -n payu

# Check resource usage
oc top nodes
oc top pods -n payu

# Check for resource constraints
oc get pods -n payu -o json | jq '.items[] | select(.status.phase!="Running") | .metadata.name'
```

## Resolution Strategies

### Strategy 1: Scale Up Resources
```bash
# Increase replicas for affected services
oc scale dc/account-service -n payu --replicas=5
oc scale dc/transaction-service -n payu --replicas=5

# Verify scaling
oc get pods -n payu -w
```

### Strategy 2: Restart Affected Services
```bash
# Rollout restart for stuck deployments
oc rollout restart dc/account-service -n payu
oc rollout status dc/account-service -n payu

# Monitor the restart
oc logs -f -n payu $(oc get pods -n payu -l app=payu,service=account-service -o name | head -1)
```

### Strategy 3: Adjust Resource Limits
```bash
# Update resource requests/limits
oc set resources dc/account-service -n payu \
  --requests=cpu=1000m,memory=2Gi \
  --limits=cpu=2000m,memory=4Gi

# Apply changes
oc rollout latest dc/account-service -n payu
```

### Strategy 4: Enable Additional Capacity
```bash
# Scale up cluster nodes (if using cluster autoscaler)
oc autoscale dc/account-service -n payu --min=3 --max=10 --cpu-percent=70

# Enable cluster autoscaler (if not already enabled)
oc edit clusterresourcequota
```

## Verification

### Confirm Service Recovery
```bash
# Run smoke tests
for service in account-service transaction-service wallet-service; do
  curl -f http://$service.payu.svc.cluster.local:80/actuator/health || echo "FAIL: $service"
done

# Check availability metrics
curl -s http://prometheus.payu.svc:9090/api/v1/query \
  -d 'query=avg(rate(up{job=~"payu-.*"}[5m]))' | jq '.data.result[0].value[1]'
```

### Monitor Error Budget Recovery
```bash
# Calculate current error budget
curl -s http://prometheus.payu.svc:9090/api/v1/query \
  -d 'query=(1 - avg(rate(up{job=~"payu-.*"}[30d]))) / 0.001 * 100' | jq '.data.result[0].value[1]'
```

## Prevention

### Long-term Fixes
1. **Implement Circuit Breakers**: Add resilience patterns to prevent cascading failures
2. **Optimize Resource Allocation**: Use VPA to right-size resource requests
3. **Improve Monitoring**: Add earlier warning thresholds for proactive intervention
4. **Capacity Planning**: Regular reviews of resource utilization and growth trends

### Related Alerts
- `ErrorBudgetExhausted`
- `ServiceDown`
- `HighMemoryUsage`
- `CriticalMemoryUsage`

## Escalation
- **Level 1**: Platform Team on-call (via PagerDuty)
- **Level 2**: Platform Engineering Lead (if not resolved in 30 minutes)
- **Level 3**: CTO/VP Engineering (if not resolved in 1 hour)

## Metrics to Monitor During Incident
- `up{job=~"payu-.*"}`
- `payu_slo_composite_score`
- `http_server_requests_seconds_count{status=~"5.."}`
- `jvm_memory_used_bytes{area="heap"}`
- `rate(container_cpu_usage_seconds_total[5m])`

## Notes
- Document all actions taken in the incident timeline
- Update this runbook with any new findings or solutions
- Conduct a post-incident review after resolution
