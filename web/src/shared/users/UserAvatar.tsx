import { useThumbnail } from "../assets";
import { Avatar } from "../ui";
import { UNKNOWN_NAME, useUser } from "./users";

/** The picture of a person, or their initials. */
export function UserAvatar({ id, size }: { id: string; size?: number }) {
  const user = useUser(id);
  const { data: src } = useThumbnail(user?.avatarAssetId, 256);
  return (
    <Avatar id={id} name={user?.displayName ?? UNKNOWN_NAME} src={src} {...(size && { size })} />
  );
}
