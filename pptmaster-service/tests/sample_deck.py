"""A small deck covering every layout; used by tests and as an API example."""

DIAGRAM_SVG = (
    '<circle cx="380" cy="110" r="44" fill="#24476F"/>'
    '<text x="380" y="122" fill="#FFFFFF" font-size="32" text-anchor="middle">7</text>'
    '<line x1="350" y1="145" x2="240" y2="290" stroke="#5B6B7F" stroke-width="4"/>'
    '<line x1="410" y1="145" x2="520" y2="290" stroke="#5B6B7F" stroke-width="4"/>'
    '<circle cx="220" cy="320" r="40" fill="#6F9BCC"/>'
    '<text x="220" y="331" fill="#FFFFFF" font-size="30" text-anchor="middle">3</text>'
    '<circle cx="540" cy="320" r="40" fill="#6F9BCC"/>'
    '<text x="540" y="331" fill="#FFFFFF" font-size="30" text-anchor="middle">9</text>'
)

SLIDES = [
    {"index": 1, "layout": "cover", "title": "Red-Black Trees",
     "slots": {"subtitle": "CS353FZ Data Structures · Week 7", "author": "Dr. Jane Murphy", "date": "25 November 2026"},
     "notes": "Welcome everyone."},
    {"index": 2, "layout": "agenda", "title": "Today's Lecture",
     "slots": {"items": {"blocks": [{"type": "bullets", "items": ["Why balance matters", "The five colour rules", "Insertion and fix-up", "Practice"]}]}}},
    {"index": 3, "layout": "section", "title": "Insertion and Fix-up",
     "slots": {"number": "03", "description": "Keeping the tree balanced after every insert"}},
    {"index": 4, "layout": "content", "title": "Insertion: the Idea",
     "slots": {"body": {"blocks": [
         {"type": "paragraph", "text": "Insert as in a normal BST, then repair the colours."},
         {"type": "bullets", "items": ["Colour the new node red", {"text": "If its parent is red, a rule is broken", "items": ["recolour or rotate"]}]},
         {"type": "code", "language": "java", "code": "node.color = RED;\nfixUp(node);"}]}},
     "notes": "Draw the example on the board."},
    {"index": 5, "layout": "two_column", "title": "Two Fix-up Cases",
     "slots": {"left": {"blocks": [{"type": "heading", "text": "Case 1: uncle is red"}, {"type": "bullets", "items": ["Recolour parent and uncle", "Move up two levels"]}]},
               "right": {"blocks": [{"type": "heading", "text": "Case 2/3: uncle is black"}, {"type": "bullets", "items": ["Rotate", "Swap colours"]}]}}},
    {"index": 6, "layout": "diagram", "title": "Left Rotation",
     "slots": {"diagram": {"blocks": [{"type": "svg", "svg": DIAGRAM_SVG}]},
               "caption": {"blocks": [{"type": "paragraph", "text": "After a left rotation, node 7 becomes the new subtree root."}]}}},
    {"index": 7, "layout": "exercise", "title": "Try It Yourself",
     "slots": {"body": {"blocks": [{"type": "paragraph", "text": "Insert 10, 20, 30, 15, 25 into an empty red-black tree. Draw the tree after each insertion."}]}}},
    {"index": 8, "layout": "summary", "title": "Summary",
     "slots": {"body": {"blocks": [{"type": "bullets", "items": ["Every path has the same number of black nodes", "Height stays O(log n)"]}]}}},
    {"index": 9, "layout": "closing", "title": "Questions?",
     "slots": {"subtitle": "Next week: B-Trees", "contact": "jane.murphy@mu.ie"}},
]

DECK = {"template": "maynooth-light", "title": "Red-Black Trees", "footer": "CS353FZ · Week 7", "slides": SLIDES}
