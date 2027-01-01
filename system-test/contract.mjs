import { readFileSync } from 'node:fs';

/**
 * Real answers must match the documented OpenAPI schemas. The apps generate typed clients from openapi.json, so an
 * undocumented field (or a missing documented one) is a bug no compiler can see.
 */
export const spec = JSON.parse(
  readFileSync(new URL('../gateway-server/src/main/resources/docs/openapi.json', import.meta.url)),
);

const patterns = Object.entries(spec.paths).map(([path, operations]) => ({
  path,
  operations,
  re: new RegExp(`^${path.replace(/\{[^}]+\}/g, '[^/]+')}$`),
  params: (path.match(/\{/g) ?? []).length,
}));

/** The documented operation for a real request; the path with the fewest {parameters} wins. */
function operation(method, path) {
  const match = patterns
    .filter((p) => p.re.test(path) && p.operations[method.toLowerCase()])
    .sort((a, b) => a.params - b.params)[0];
  return match && { name: `${method} ${match.path}`, ...match.operations[method.toLowerCase()] };
}

/** Where the documentation was always wrong: the previous server answered this status too, documented under another. */
const DOCUMENTED_AS = { 'POST /api/v1/uploads': { 201: 200 } };

/** And these it has always returned without documenting them. */
const UNDOCUMENTED = /^GET \/api\/v1\/admin\/audit-logs\.items\[\d+\]\.(userAgent|metadata): returned but NOT documented$/;

/** Names of the operations whose answers were checked. */
export const checked = new Set();

/** What is wrong with this answer, or an empty list. */
export function problems(method, url, status, body) {
  const op = operation(method, url.split('?')[0]);
  if (!op) return [`${method} ${url} is not documented`];
  const response = op.responses[DOCUMENTED_AS[op.name]?.[status] ?? status];
  if (!response) return [`${op.name}: status ${status} is not documented`];
  const schema = response.content?.['application/json']?.schema;
  checked.add(op.name);
  if (!schema) return [];
  const errors = [];
  validate(schema, body, op.name, errors);
  return errors.filter((e) => !UNDOCUMENTED.test(e));
}

function validate(schema, value, path, errors) {
  if (schema.$ref) return validate(spec.components.schemas[schema.$ref.split('/').pop()], value, path, errors);
  if (value === null) {
    // `allOf: [$ref], nullable` is how the documentation marks an optional object.
    if (!schema.nullable) errors.push(`${path}: null but not nullable`);
    return;
  }
  if (schema.allOf) return schema.allOf.forEach((s) => validate(s, value, path, errors));
  if (schema.type === 'array') {
    if (!Array.isArray(value)) return void errors.push(`${path}: expected an array`);
    return value.forEach((v, i) => validate(schema.items ?? {}, v, `${path}[${i}]`, errors));
  }
  if (schema.properties) {
    if (typeof value !== 'object') return void errors.push(`${path}: expected an object`);
    for (const key of Object.keys(value))
      if (!(key in schema.properties)) errors.push(`${path}.${key}: returned but NOT documented`);
    for (const key of schema.required ?? [])
      if (!(key in value)) errors.push(`${path}.${key}: documented as required but missing`);
    for (const [key, sub] of Object.entries(schema.properties))
      if (key in value) validate(sub, value[key], `${path}.${key}`, errors);
    return;
  }
  if (schema.enum && !schema.enum.includes(value)) errors.push(`${path}: ${value} is not one of ${schema.enum}`);
  const want = schema.type === 'integer' ? 'number' : schema.type;
  if (want && typeof value !== want) errors.push(`${path}: expected ${want}, got ${typeof value}`);
}
