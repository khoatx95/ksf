export function Problem({ text }: { text: string | undefined }) {
  return text === undefined ? null : (
    <p role="alert" className="problem">
      {text}
    </p>
  );
}

export function More({ onClick }: { onClick: (() => void) | undefined }) {
  return onClick === undefined ? null : (
    <button type="button" onClick={onClick}>
      Show more
    </button>
  );
}

export function When({ time }: { time: string }) {
  return <time dateTime={time}>{new Date(time).toLocaleString()}</time>;
}
