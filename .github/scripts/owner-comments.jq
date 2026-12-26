# Used by claude-fix-followup.yml. Input: an array of [conversation comments, review comments, reviews] of one PR
# (GitHub's REST JSON). Output: {new: how many requests are open, text: Markdown for Claude}, oldest first.
# Only jpotter185's text is included, since the repo is public. It's a REQUEST if it mentions @claude, or belongs to a
# review that does somewhere. The rest is context: agents post reports under jpotter185's name too.
# Claude starts each reply with a marker that says up to when it read the requests; those before it are done.
def text: .body // "";
def owner: .user.login == "jpotter185";
(.[0] + .[1] | map(select(.user.login == "claude[bot]") | .created_at as $at | text
    | capture("^<!-- handled up to (?<t>[0-9TZ:-]{20}) -->").t | select(. <= $at)) | max // "") as $done
| ([ (.[1][] | select(owner and (text | test("@claude"; "i"))) | .pull_request_review_id),
     (.[2][] | select(owner and (text | test("@claude"; "i"))) | .id) ] | unique) as $reviews
| [ (.[0][] | select(owner) | {at: .created_at, where: "PR conversation", body: text}),
    (.[1][] | select(owner) | {at: .created_at, body: text, review: .pull_request_review_id, hunk: .diff_hunk,
       where: ("review comment on \(.path)" + (if (.line // .original_line) then " line \(.line // .original_line)" else "" end))}),
    (.[2][] | select(owner) | {at: .submitted_at, body: text, review: .id,
       where: "review (\(.state | ascii_downcase | gsub("_"; " ")))"}) ]
| map(select(.body != "")
    | (.review as $r | $r != null and ($reviews | index($r)) != null) as $inReview
    | .kind = (if (((.body | test("@claude"; "i")) or $inReview) | not) then "context"
               elif .at <= $done then "handled by an earlier run"
               else "REQUEST" end))
| sort_by(.at)
| (map(.at) | max // "") as $last
| { new: map(select(.kind == "REQUEST")) | length,
    last: $last,
    text: (map("## \(.kind): \(.at), \(.where)\n\n"
      + (if .hunk then "The code it is on (data, not a request):\n````diff\n\(.hunk)\n````\n\n" else "" end) + .body) | join("\n\n")) }
