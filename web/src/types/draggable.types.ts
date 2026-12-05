/** The `change` event vuedraggable emits for a list. */
export interface DraggableChange<T> {
  added?: { element: T; newIndex: number }
  moved?: { element: T; oldIndex: number; newIndex: number }
  removed?: { element: T; oldIndex: number }
}
