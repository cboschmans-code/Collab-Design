/** Text of the server with what matched between `<mark>` tags. Anything else in it is just text. */
export function Snippet({ text }: { text: string }) {
  return (
    <>
      {text.split("<mark>").map((part, index) => {
        if (index === 0) return part;
        const [marked = "", ...rest] = part.split("</mark>");
        return (
          <span key={index}>
            <mark className="rounded-sm bg-amber-200">{marked}</mark>
            {rest.join("</mark>")}
          </span>
        );
      })}
    </>
  );
}
