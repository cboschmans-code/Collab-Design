/** Stands in for a screen that is not built yet. */
export function Placeholder({ title }: { title: string }) {
  return <h1 className="text-xl font-semibold">{title}</h1>;
}
