'use client'

import { useEffect, useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { MessageSquare, Users, BadgeCheck, Clock, Inbox } from 'lucide-react'
import { LoadingScreen } from '@/components/ui/spinner'
import { createClient } from '@/lib/supabase/client'
import { toast } from 'sonner'
import { AdminMikvahList } from '@/components/admin/AdminMikvahList'
import { AdminReviewList } from '@/components/admin/AdminReviewList'
import { AdminUserManagement } from '@/components/admin/AdminUserManagement'
import { AdminEditDialog } from '@/components/admin/AdminEditDialog'
import { AdminHechsherList } from '@/components/admin/AdminHechsherList'
import { AdminMinyanSuggestions } from '@/components/admin/AdminMinyanSuggestions'
import { AdminSuggestions } from '@/components/admin/AdminSuggestions'
import { usePendingSuggestions } from '@/lib/hooks/useSuggestions'
import { usePendingMinyanSuggestions } from '@/lib/hooks/useMinyanSuggestions'
import { ConfirmDialog } from '@/components/ui/confirm-dialog'
import { useAdminApproved, ADMIN_PAGE } from '@/lib/hooks/useAdmin'
import { Input } from '@/components/ui/input'
import { CATEGORIES, CATEGORY_LABEL_KEY } from '@/lib/place-categories'
import type { PlaceCategory } from '@/lib/supabase/database.types'
import { useAdminMikvahs, useAdminUsers, useApproveMikvah, useRejectMikvah, useDeleteMikvah, useUpdateUserRole } from '@/lib/hooks/useAdmin'
import { useAdminReviews, useApproveReview, useDeleteReview } from '@/lib/hooks/useAdmin'
import type { Mikvah } from '@/lib/types'

export default function AdminPage() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [editingMikvah, setEditingMikvah] = useState<Mikvah | null>(null)
  const [deleteConfirm, setDeleteConfirm] = useState<{ type: 'mikvah' | 'review', id: string } | null>(null)
  const supabase = createClient()

  // React Query hooks for data fetching
  const { data: mikvahs = [], isLoading: mikvahsLoading } = useAdminMikvahs()
  const { data: users = [], isLoading: usersLoading } = useAdminUsers()
  const { data: reviews = [], isLoading: reviewsLoading } = useAdminReviews()

  // Mutation hooks for actions
  const approveMikvah = useApproveMikvah()
  const rejectMikvah = useRejectMikvah()
  const deleteMikvah = useDeleteMikvah()
  const updateUserRole = useUpdateUserRole()
  const approveReview = useApproveReview()
  const deleteReview = useDeleteReview()

  const pendingMikvahs = mikvahs
  const { data: minyanSuggestions } = usePendingMinyanSuggestions()
  const { data: suggestions } = usePendingSuggestions()
  // Approved: one tab at a time, searched on the server
  const [approvedCategory, setApprovedCategory] = useState<PlaceCategory>('mikvah')
  const [approvedSearch, setApprovedSearch] = useState('')
  const [approvedSearchLive, setApprovedSearchLive] = useState('')
  useEffect(() => {
    const id = setTimeout(() => setApprovedSearch(approvedSearchLive), 300)
    return () => clearTimeout(id)
  }, [approvedSearchLive])
  const { data: approved } = useAdminApproved(approvedCategory, approvedSearch)
  const approvedMikvahs = approved?.rows || []

  const handleEditMikvah = (mikvah: Mikvah) => {
    setEditingMikvah(mikvah)
  }

  const handleSaveEdit = async (mikvahId: string, updates: Partial<Mikvah>) => {
    // Send only editable columns: the form holds the whole row, and the generated
    // `location` column (and id / timestamps) can't be written.
    const {
      id: _id, created_at: _c, updated_at: _u, submitted_by: _s,
      location: _l, averageRating: _r, reviewCount: _n, distance: _d,
      ...editable
    } = updates as Partial<Mikvah> & Record<string, unknown>
    const { error } = await supabase
      .from('places')
      .update(editable)
      .eq('id', mikvahId)

    if (!error) {
      setEditingMikvah(null)
      queryClient.invalidateQueries({ queryKey: ['admin', 'mikvahs'] })
      queryClient.invalidateQueries({ queryKey: ['places'] })
      queryClient.invalidateQueries({ queryKey: ['mikvah', mikvahId] })
      toast.success('Saved')
    } else {
      console.error('Update failed:', error)
      toast.error(`Could not save: ${error.message}`)
      throw error
    }
  }

  const isLoading = mikvahsLoading || usersLoading || reviewsLoading

  if (isLoading) {
    return <LoadingScreen message={t('common.loading')} />
  }

  return (
    <div className="container max-w-7xl py-8">
      <h1 className="text-3xl font-bold mb-8">{t('admin.title')}</h1>

      <Tabs defaultValue="pending" className="space-y-6">
        <TabsList className="w-full justify-start overflow-x-auto">
          <TabsTrigger value="pending">
            {t('admin.pending')} ({pendingMikvahs.length})
          </TabsTrigger>
          <TabsTrigger value="approved">
            {t('admin.approved')}
          </TabsTrigger>
          <TabsTrigger value="reviews">
            <MessageSquare className="h-4 w-4 mr-2" />
            Reviews ({reviews.length})
          </TabsTrigger>
          <TabsTrigger value="suggestions">
            <Inbox className="h-4 w-4 mr-2" />
            {t('suggestions.tab')} ({(suggestions?.corrections.length ?? 0) + (suggestions?.reports.length ?? 0)})
          </TabsTrigger>
          <TabsTrigger value="minyanim">
            <Clock className="h-4 w-4 mr-2" />
            {t('minyan.updates')} ({minyanSuggestions?.rows.length ?? 0})
          </TabsTrigger>
          <TabsTrigger value="hechshers">
            <BadgeCheck className="h-4 w-4 mr-2" />
            Hechshers
          </TabsTrigger>
          <TabsTrigger value="users">
            <Users className="h-4 w-4 mr-2" />
            {t('admin.manageUsers')} ({users.length})
          </TabsTrigger>
        </TabsList>

        <TabsContent value="pending">
          <AdminMikvahList
            mikvahs={pendingMikvahs}
            showActions="pending"
            onEdit={handleEditMikvah}
            emptyMessage={t('admin.noSubmissions')}
            onApprove={(id) => approveMikvah.mutate(id)}
            onReject={(id) => rejectMikvah.mutate(id)}
          />
        </TabsContent>

        <TabsContent value="approved" className="space-y-4">
          <div className="flex flex-col sm:flex-row gap-2">
            <div className="flex gap-1 rounded-lg border p-1 w-fit">
              {CATEGORIES.map(c => (
                <button
                  key={c}
                  onClick={() => setApprovedCategory(c)}
                  className={`px-3 py-1.5 rounded-md text-sm font-medium ${c === approvedCategory ? 'bg-primary text-primary-foreground' : 'hover:bg-muted'}`}
                >
                  {t(CATEGORY_LABEL_KEY[c])}
                </button>
              ))}
            </div>
            <Input
              placeholder="Search name or address..."
              value={approvedSearchLive}
              onChange={e => setApprovedSearchLive(e.target.value)}
              className="sm:max-w-xs"
            />
          </div>
          <p className="text-sm text-muted-foreground">
            {approved ? (approved.total > ADMIN_PAGE
              ? `Showing ${ADMIN_PAGE} of ${approved.total.toLocaleString()} - search to find one`
              : `${approved.total.toLocaleString()} found`) : ''}
          </p>
          <AdminMikvahList
            mikvahs={approvedMikvahs}
            showActions="approved"
            emptyMessage="No approved mikvahs yet"
            onEdit={handleEditMikvah}
            onDelete={(id) => setDeleteConfirm({ type: 'mikvah', id })}
          />
        </TabsContent>

        <TabsContent value="reviews">
          <AdminReviewList
            reviews={reviews}
            onApprove={(id) => approveReview.mutate(id)}
            onDelete={(id) => setDeleteConfirm({ type: 'review', id })}
          />
        </TabsContent>

        <TabsContent value="suggestions">
          <AdminSuggestions />
        </TabsContent>

        <TabsContent value="minyanim">
          <AdminMinyanSuggestions />
        </TabsContent>

        <TabsContent value="hechshers">
          <AdminHechsherList />
        </TabsContent>

        <TabsContent value="users">
          <AdminUserManagement
            users={users}
            onToggleRole={(userId, currentRole) =>
              updateUserRole.mutate({ userId, role: currentRole === 'admin' ? 'user' : 'admin' })
            }
          />
        </TabsContent>
      </Tabs>

      <AdminEditDialog
        mikvah={editingMikvah}
        open={!!editingMikvah}
        onOpenChange={(open) => !open && setEditingMikvah(null)}
        onSave={handleSaveEdit}
      />

      <ConfirmDialog
        open={!!deleteConfirm}
        onOpenChange={(open) => !open && setDeleteConfirm(null)}
        onConfirm={() => {
          if (deleteConfirm) {
            if (deleteConfirm.type === 'mikvah') {
              deleteMikvah.mutate(deleteConfirm.id)
            } else {
              deleteReview.mutate(deleteConfirm.id)
            }
            setDeleteConfirm(null)
          }
        }}
        title={`Delete ${deleteConfirm?.type === 'mikvah' ? 'Mikvah' : 'Review'}?`}
        description={`Are you sure you want to delete this ${deleteConfirm?.type}? This action cannot be undone.`}
        confirmText="Delete"
        cancelText="Cancel"
        variant="destructive"
      />
    </div>
  )
}
