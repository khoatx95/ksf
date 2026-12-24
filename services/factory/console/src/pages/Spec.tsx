/** The spec of a design: every section it has, so nothing the agent wrote stays hidden. */
export function Spec({ spec }: { spec: unknown }) {
  return (
    <>
      <h2>Spec</h2>
      {Object.entries(spec as Record<string, unknown>).map(([section, value]) => (
        <div key={section}>
          <h3>{title(section)}</h3>
          <Value value={value} />
        </div>
      ))}
    </>
  );
}

function title(key: string): string {
  const words = key.replace(/([A-Z])/g, ' $1').toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

function Value({ value }: { value: unknown }) {
  if (Array.isArray(value)) {
    return value.length === 0 ? (
      <p>None.</p>
    ) : (
      <ul>
        {value.map((entry: unknown, index) => (
          <li key={index}>
            <Value value={entry} />
          </li>
        ))}
      </ul>
    );
  }
  if (typeof value === 'object' && value !== null) {
    return (
      <dl>
        {Object.entries(value as Record<string, unknown>).map(([key, entry]) => (
          <div key={key}>
            <dt>{title(key)}</dt>
            <dd>
              <Value value={entry} />
            </dd>
          </div>
        ))}
      </dl>
    );
  }
  const text = String(value);
  return <>{text === '' ? <em>No answer</em> : text}</>;
}
