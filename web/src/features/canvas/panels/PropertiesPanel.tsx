import {
  type Arrangement,
  FONTS,
  isColour,
  type NodeChanges,
  type PlainNode,
  updatePage,
} from "@collab/canvas-model";
import { ArrowDown, ArrowDownToLine, ArrowUp, ArrowUpToLine } from "lucide-react";
import { type ReactNode, useId, useState } from "react";
import { IconButton } from "@/shared/ui";
import { useCanEdit, useEditor, useEditorState, useSelected, useView } from "../context";
import { DEFAULT_INK } from "../scene/fonts";
import { Panel } from "./Panel";

export function PropertiesPanel() {
  const selected = useSelected();
  const canEdit = useCanEdit();
  return (
    <Panel title="Properties" className="min-h-0 overflow-y-auto">
      <fieldset
        // Another selection starts with fresh fields.
        key={selected.map((it) => it.id).join()}
        disabled={!canEdit}
        className="flex flex-col gap-4 px-3 pb-4 text-sm"
      >
        {selected.length === 0 ? <PageFields /> : <NodeFields nodes={selected} />}
      </fieldset>
    </Panel>
  );
}

function PageFields() {
  const { session } = useEditor();
  const { view } = useView();
  const pageId = useEditorState((it) => it.pageId);
  const page = view.pages.find((it) => it.id === pageId);
  if (!page) return null;
  return (
    <ColourField
      label="Background"
      value={page.background}
      onChange={(background) =>
        session.type((doc) => updatePage(doc, page.id, { background: background ?? "#ffffff" }))
      }
    />
  );
}

/** The value that all of them have, or undefined. */
function same<T>(nodes: readonly PlainNode[], read: (node: PlainNode) => T): T | undefined {
  const [first, ...others] = nodes.map(read);
  return others.every((it) => it === first) ? first : undefined;
}

function NodeFields({ nodes }: { nodes: PlainNode[] }) {
  const { commands } = useEditor();
  const ids = nodes.map((it) => it.id);
  const set = (changes: NodeChanges) => commands.update(ids, changes);
  const setSmoothly = (changes: NodeChanges) => commands.updateSmoothly(ids, changes);
  const has = (...types: PlainNode["type"][]) => nodes.every((it) => types.includes(it.type));
  const texts = nodes.filter((it) => it.type === "text");
  const images = nodes.filter((it) => it.type === "image");
  const frames = nodes.filter((it) => it.type === "frame");
  const lines = nodes.filter((it) => it.type === "connector");
  const isAll = (some: readonly PlainNode[]) => some.length === nodes.length;
  return (
    <>
      {lines.length === 0 && (
        <Grid>
          <NumberField label="X" value={same(nodes, (it) => it.x)} onChange={(x) => set({ x })} />
          <NumberField label="Y" value={same(nodes, (it) => it.y)} onChange={(y) => set({ y })} />
          <NumberField
            label="Width"
            min={1}
            value={same(nodes, (it) => it.width)}
            onChange={(width) => set({ width })}
          />
          <NumberField
            label="Height"
            min={1}
            value={same(nodes, (it) => it.height)}
            onChange={(height) => set({ height })}
          />
          <NumberField
            label="Rotation"
            value={same(nodes, (it) => it.rotation)}
            onChange={(rotation) => set({ rotation })}
          />
        </Grid>
      )}
      <Grid>
        <NumberField
          label="Opacity %"
          min={0}
          max={100}
          value={same(nodes, (it) => Math.round(it.opacity * 100))}
          onChange={(it) => set({ opacity: it / 100 })}
        />
        {has("rect", "frame", "image") && (
          <NumberField
            label="Corners"
            min={0}
            value={same(nodes, (it) => it.style.cornerRadius ?? 0)}
            onChange={(cornerRadius) => set({ style: { cornerRadius } })}
          />
        )}
      </Grid>
      {has("rect", "ellipse", "frame", "text") && (
        <ColourField
          label={isAll(texts) ? "Colour" : "Fill"}
          value={same(nodes, (it) => it.style.fill ?? (it.type === "text" ? DEFAULT_INK : null))}
          canBeNone={texts.length === 0}
          onChange={(fill) => setSmoothly({ style: { fill } })}
        />
      )}
      {texts.length === 0 && (
        <>
          <ColourField
            label={isAll(lines) ? "Colour" : "Border"}
            value={same(
              nodes,
              (it) => it.style.stroke ?? (it.type === "connector" ? DEFAULT_INK : null),
            )}
            canBeNone={lines.length === 0}
            onChange={(stroke) => setSmoothly({ style: { stroke } })}
          />
          <Grid>
            <NumberField
              label={isAll(lines) ? "Thickness" : "Border width"}
              min={0}
              max={1000}
              value={same(nodes, (it) => it.style.strokeWidth ?? 1)}
              onChange={(strokeWidth) => set({ style: { strokeWidth } })}
            />
          </Grid>
        </>
      )}
      {isAll(texts) && (
        <Grid>
          <Choice
            label="Font"
            value={same(texts, (it) => (it as (typeof texts)[number]).fontFamily)}
            options={FONTS.map((it) => [it, it])}
            onChange={(fontFamily) => set({ fontFamily })}
          />
          <NumberField
            label="Size"
            min={1}
            max={1000}
            value={same(texts, (it) => (it as (typeof texts)[number]).fontSize)}
            onChange={(fontSize) => set({ fontSize })}
          />
          <Choice
            label="Weight"
            value={same(texts, (it) => String((it as (typeof texts)[number]).fontWeight))}
            options={[
              ["400", "Regular"],
              ["600", "Semibold"],
              ["700", "Bold"],
            ]}
            onChange={(weight) => set({ fontWeight: Number(weight) })}
          />
          <Choice
            label="Align"
            value={same(texts, (it) => (it as (typeof texts)[number]).align)}
            options={[
              ["left", "Left"],
              ["center", "Centre"],
              ["right", "Right"],
            ]}
            onChange={(align) => set({ align: align as "left" })}
          />
        </Grid>
      )}
      {isAll(images) && (
        <Choice
          label="Picture"
          value={same(images, (it) => (it as (typeof images)[number]).fit)}
          options={[
            ["cover", "Fill the box"],
            ["contain", "Fit in the box"],
            ["fill", "Stretch"],
          ]}
          onChange={(fit) => set({ fit: fit as "cover" })}
        />
      )}
      {isAll(frames) && (
        <Check
          label="Cut off what sticks out"
          value={same(frames, (it) => (it as (typeof frames)[number]).clipContent)}
          onChange={(clipContent) => set({ clipContent })}
        />
      )}
      {isAll(lines) && (
        <>
          <Check
            label="Arrow at the start"
            value={same(lines, (it) => (it as (typeof lines)[number]).arrowStart)}
            onChange={(arrowStart) => set({ arrowStart })}
          />
          <Check
            label="Arrow at the end"
            value={same(lines, (it) => (it as (typeof lines)[number]).arrowEnd)}
            onChange={(arrowEnd) => set({ arrowEnd })}
          />
        </>
      )}
      <Order />
    </>
  );
}

const ORDERS: [Arrangement, string, typeof ArrowUp][] = [
  ["front", "Bring to front", ArrowUpToLine],
  ["forward", "Bring forward", ArrowUp],
  ["backward", "Send backward", ArrowDown],
  ["back", "Send to back", ArrowDownToLine],
];

function Order() {
  const { commands } = useEditor();
  return (
    <div className="flex gap-1">
      {ORDERS.map(([how, label, Icon]) => (
        <IconButton key={how} label={label} onClick={() => commands.arrange(how)}>
          <Icon size={16} />
        </IconButton>
      ))}
    </div>
  );
}

const Grid = ({ children }: { children: ReactNode }) => (
  <div className="grid grid-cols-2 gap-2">{children}</div>
);

const FIELD = "w-full min-w-0 rounded border border-slate-300 bg-white px-2 py-1";
const LABEL = "text-xs text-slate-600";

/** Takes a number on Enter or when one leaves. Empty when the selection differs. */
function NumberField({
  label,
  value,
  min = -1_000_000,
  max = 1_000_000,
  onChange,
}: {
  label: string;
  value: number | undefined;
  min?: number;
  max?: number;
  onChange: (value: number) => void;
}) {
  const id = useId();
  const shown = value === undefined ? "" : String(Math.round(value * 100) / 100);
  const [typed, setTyped] = useState<string | null>(null);
  const finish = () => {
    if (typed === null) return;
    setTyped(null);
    const number = Number(typed.replace(",", "."));
    if (typed.trim() === "" || !Number.isFinite(number) || typed === shown) return;
    onChange(Math.min(Math.max(number, min), max));
  };
  return (
    <div className="flex flex-col gap-0.5">
      <label htmlFor={id} className={LABEL}>
        {label}
      </label>
      <input
        id={id}
        inputMode="decimal"
        autoComplete="off"
        placeholder={value === undefined ? "Mixed" : undefined}
        value={typed ?? shown}
        className={FIELD}
        onChange={(event) => setTyped(event.target.value)}
        onBlur={finish}
        onKeyDown={(event) => {
          if (event.key === "Enter") finish();
          if (event.key === "Escape") setTyped(null);
        }}
      />
    </div>
  );
}

function ColourField({
  label,
  value,
  canBeNone = false,
  onChange,
}: {
  label: string;
  /** Null for none, undefined when the selection differs. */
  value: string | null | undefined;
  canBeNone?: boolean;
  onChange: (value: string | null) => void;
}) {
  const id = useId();
  return (
    <div className="flex items-center gap-2">
      <label htmlFor={id} className={`w-20 ${LABEL}`}>
        {label}
      </label>
      <input
        id={id}
        type="color"
        value={isColour(value) ? value : "#ffffff"}
        onChange={(event) => onChange(event.target.value)}
        className={`h-7 w-10 rounded border border-slate-300 bg-white p-0.5 ${value ? "" : "opacity-40"}`}
      />
      {canBeNone && value !== null && (
        <button
          type="button"
          aria-label={`No ${label.toLowerCase()}`}
          className="text-xs text-accent underline"
          onClick={() => onChange(null)}
        >
          None
        </button>
      )}
      {value === undefined && <span className="text-xs text-slate-500">Mixed</span>}
    </div>
  );
}

function Choice({
  label,
  value,
  options,
  onChange,
}: {
  label: string;
  value: string | undefined;
  options: [value: string, text: string][];
  onChange: (value: string) => void;
}) {
  const id = useId();
  return (
    <div className="flex flex-col gap-0.5">
      <label htmlFor={id} className={LABEL}>
        {label}
      </label>
      <select
        id={id}
        value={value ?? ""}
        className={FIELD}
        onChange={(event) => onChange(event.target.value)}
      >
        {!options.some(([it]) => it === value) && <option value="">{value ?? "Mixed"}</option>}
        {options.map(([it, text]) => (
          <option key={it} value={it}>
            {text}
          </option>
        ))}
      </select>
    </div>
  );
}

function Check({
  label,
  value,
  onChange,
}: {
  label: string;
  value: boolean | undefined;
  onChange: (value: boolean) => void;
}) {
  return (
    <label className="flex items-center gap-2">
      <input
        type="checkbox"
        checked={value === true}
        onChange={(event) => onChange(event.target.checked)}
      />
      {label}
    </label>
  );
}
