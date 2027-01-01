{{- define "dishdash.labels" -}}
app.kubernetes.io/name: {{ .name }}
app.kubernetes.io/part-of: dishdash
app.kubernetes.io/managed-by: {{ .root.Release.Service }}
{{- end }}

{{/* What a service needs to know about this environment, besides the shared env. */}}
{{- define "dishdash.env" -}}
{{- $v := .root.Values }}
{{- $env := dict }}
{{- if ne (toString .service.shared) "false" }}
{{- $env = merge $env $v.env (dict "KAFKA_BROKERS" $v.aws.kafkaBrokers) }}
{{- end }}
{{- with .service.database }}
{{- $env = merge $env (dict "DB_HOST" $v.aws.databaseHost "DB_NAME" . "DB_USERNAME" .) }}
{{- end }}
{{- if eq .name "payment-service" }}
{{- $env = merge $env (dict "PUBLIC_API_URL" (printf "https://%s" $v.host)) }}
{{- end }}
{{- if eq .name "media-service" }}
{{- $env = merge $env (dict "S3_BUCKET" $v.aws.filesBucket "S3_PUBLIC_BASE_URL" $v.aws.filesPublicUrl) }}
{{- end }}
{{- toYaml (mergeOverwrite $env (.service.env | default dict)) }}
{{- end }}
