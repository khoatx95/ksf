import { diffLines } from 'diff';
import type { Design } from '../api';

interface File {
  name: string;
  before: string;
  after: string;
}

/** The files of a design as text, the spec laid out one field per line. */
function files(design: Design): Map<string, string> {
  return new Map([
    ['Spec', JSON.stringify(design.spec, null, 2)],
    ['openapi.yaml', design.contract],
    ...design.migrations.map((migration) => [migration.path, migration.sql] as const),
  ]);
}

function changed(earlier: Design, current: Design): File[] {
  const before = files(earlier);
  const after = files(current);
  return [...new Set([...before.keys(), ...after.keys()])]
    .map((name) => ({ name, before: before.get(name) ?? '', after: after.get(name) ?? '' }))
    .filter((file) => file.before !== file.after);
}

export function Changes({ earlier, current }: { earlier: Design; current: Design }) {
  const differences = changed(earlier, current);
  return (
    <>
      <h3>Differences to design version {earlier.version}</h3>
      {differences.length === 0 && <p>The content is the same.</p>}
      {differences.map((file) => (
        <details key={file.name} open>
          <summary>{file.name}</summary>
          <pre>
            {diffLines(file.before, file.after).map((part, index) => {
              const [mark, kind] = part.added
                ? ['+ ', 'added']
                : part.removed
                  ? ['- ', 'removed']
                  : ['  ', 'kept'];
              return (
                <span key={index} className={kind}>
                  {part.value.replace(/\n$/, '').replace(/^/gm, mark) + '\n'}
                </span>
              );
            })}
          </pre>
        </details>
      ))}
    </>
  );
}
