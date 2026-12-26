import { findAndReplace } from "mdast-util-find-and-replace";
import { type ComponentProps, memo } from "react";
import Markdown, { type Components } from "react-markdown";
import remarkGfm from "remark-gfm";
import { useMe } from "@/shared/auth";
import { useUserName } from "@/shared/users";

type Tree = Parameters<typeof findAndReplace>[0];

const USER = /<@([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})>/g;
const EVERYONE = /(?<![\w@])@(here|channel)\b/g;

/** Mentions in the text, but not those in code. */
function remarkMentions({ everyone }: { everyone: boolean }) {
  const node = (value: string, mention: string) => ({
    // Not a text node: neighbouring texts are merged, and then the mark is lost.
    type: "emphasis" as const,
    children: [{ type: "text" as const, value }],
    data: { hName: "span", hProperties: { dataMention: mention } },
  });
  return (tree: Tree) =>
    findAndReplace(tree, [
      [USER, (whole: string, id: string) => node(whole, id)],
      ...(everyone
        ? [[EVERYONE, (whole: string) => node(whole, "everyone")] as [RegExp, typeof node]]
        : []),
    ]);
}

const components: Components = {
  a: ({ href, children }) =>
    href ? (
      <a href={href} target="_blank" rel="noopener noreferrer">
        {children}
      </a>
    ) : (
      <span>{children}</span>
    ),
  // An image from elsewhere would tell its server who reads this, and when.
  img: ({ src, alt }) =>
    typeof src === "string" ? (
      <a href={src} target="_blank" rel="noopener noreferrer">
        {alt || src}
      </a>
    ) : null,
  span: ({ children, ...props }) => {
    const mention = (props as Record<string, unknown>)["data-mention"];
    if (typeof mention !== "string") return <span>{children}</span>;
    return mention === "everyone" ? (
      <span className="rounded bg-amber-100 px-0.5 font-medium">{children}</span>
    ) : (
      <UserMention id={mention} />
    );
  },
};

type Plugins = ComponentProps<typeof Markdown>["remarkPlugins"];
const plugins: Plugins = [remarkGfm, [remarkMentions, { everyone: true }]];
const pluginsForPeople: Plugins = [remarkGfm, [remarkMentions, { everyone: false }]];

/** Only web and mail addresses. The rest, such as `javascript:`, loses its link. */
function safeUrl(url: string): string {
  return /^(https?:|mailto:)/i.test(url) ? url : "";
}

/** The text of a message: Markdown, without raw HTML. Only in a channel do @here and @channel work. */
export const MessageText = memo(function MessageText({
  text,
  everyone = true,
}: {
  text: string;
  everyone?: boolean;
}) {
  return (
    <div className="message-text">
      <Markdown
        remarkPlugins={everyone ? plugins : pluginsForPeople}
        components={components}
        urlTransform={safeUrl}
      >
        {text}
      </Markdown>
    </div>
  );
});

function UserMention({ id }: { id: string }) {
  const name = useUserName(id);
  const isMe = useMe().id === id;
  return (
    <span className={`rounded px-0.5 font-medium ${isMe ? "bg-amber-100" : "bg-accent-soft"}`}>
      @{name}
    </span>
  );
}
